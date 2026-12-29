package com.example.loginplugin;

import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.security.spec.InvalidKeySpecException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.inject.Inject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.slf4j.Logger;

@Plugin(
    id = "velocity-login",
    name = "Velocity Login",
    version = "1.0.0",
    description = "Requires players to register or log in before connecting to backend servers.",
    authors = {"Login Plugin"}
)
public final class LoginPlugin {
  private final ProxyServer proxy;
  private final Logger logger;
  private final Path dataDirectory;
  private final AccountStore accounts;
  private final Set<UUID> authenticated = ConcurrentHashMap.newKeySet();
  private final Map<UUID, RegisteredServer> pendingServers = new ConcurrentHashMap<>();

  @Inject
  public LoginPlugin(ProxyServer proxy, Logger logger, @com.velocitypowered.api.plugin.annotation.DataDirectory Path dataDirectory) {
    this.proxy = proxy;
    this.logger = logger;
    this.dataDirectory = dataDirectory;
    this.accounts = new AccountStore(dataDirectory.resolve("accounts"));
  }

  @Subscribe
  public void onProxyInitialize(ProxyInitializeEvent event) {
    try {
      Files.createDirectories(dataDirectory);
      accounts.load();
      registerCommands();
      startAuthenticationPrompts();
      proxy.getEventManager().register(this, this);
    } catch (IOException e) {
      logger.error("Could not initialize Velocity Login", e);
      throw new IllegalStateException("Could not initialize Velocity Login", e);
    }
  }

  private void registerCommands() {
    CommandManager commandManager = proxy.getCommandManager();
    CommandMeta registerMeta =
        commandManager.metaBuilder("register").aliases("reg").build();
    CommandMeta loginMeta =
        commandManager.metaBuilder("login").aliases("log", "l").build();
    commandManager.register(registerMeta, new RegisterCommand());
    commandManager.register(loginMeta, new LoginCommand());
  }

  private void startAuthenticationPrompts() {
    proxy
        .getScheduler()
        .buildTask(this, this::sendAuthenticationPrompts)
        .repeat(Duration.ofSeconds(3))
        .schedule();
  }

  private void sendAuthenticationPrompts() {
    proxy.getAllPlayers().stream()
        .filter(player -> !authenticated.contains(player.getUniqueId()))
        .forEach(
            player -> {
              Component message =
                  accounts.exists(player.getUniqueId())
                      ? Component.text("Please log in with /login <password>", NamedTextColor.YELLOW)
                      : Component.text("Please register with /register <password> <password>", NamedTextColor.YELLOW);
              player.sendMessage(message);
            });
  }

  @Subscribe
  public void onInitialServer(PlayerChooseInitialServerEvent event) {
    event.getInitialServer().ifPresent(
        server -> pendingServers.put(event.getPlayer().getUniqueId(), server));
    event.setInitialServer(null);
  }

  @Subscribe
  public void onServerPreConnect(ServerPreConnectEvent event) {
    Player player = event.getPlayer();
    if (!authenticated.contains(player.getUniqueId())) {
      pendingServers.put(player.getUniqueId(), event.getOriginalServer());
      event.setResult(ServerPreConnectEvent.ServerResult.denied());
    }
  }

  @Subscribe
  public void onDisconnect(DisconnectEvent event) {
    UUID playerId = event.getPlayer().getUniqueId();
    authenticated.remove(playerId);
    pendingServers.remove(playerId);
  }

  private final class RegisterCommand implements SimpleCommand {
    @Override
    public void execute(Invocation invocation) {
      if (!(invocation.source() instanceof Player player)) {
        invocation.source().sendMessage(Component.text("Players only.", NamedTextColor.RED));
        return;
      }

      String[] args = invocation.arguments();
      if (authenticated.contains(player.getUniqueId())) {
        player.sendMessage(Component.text("You are already logged in.", NamedTextColor.YELLOW));
        return;
      }
      if (accounts.exists(player.getUniqueId())) {
        player.sendMessage(Component.text("This account is already registered. Use /login.", NamedTextColor.RED));
        return;
      }
      if (args.length != 2 || args[0].isBlank() || !args[0].equals(args[1])) {
        player.sendMessage(Component.text("Usage: /register <password> <password>", NamedTextColor.RED));
        return;
      }
      if (args[0].length() < 8) {
        player.sendMessage(Component.text("Passwords must be at least 8 characters.", NamedTextColor.RED));
        return;
      }

      try {
        accounts.create(player.getUniqueId(), args[0]);
        authenticate(player);
      } catch (IOException | InvalidKeySpecException | NoSuchAlgorithmException e) {
        logger.error("Could not register {}", player.getUniqueId(), e);
        player.sendMessage(Component.text("Registration failed. Please try again.", NamedTextColor.RED));
      }
    }
  }

  private final class LoginCommand implements SimpleCommand {
    @Override
    public void execute(Invocation invocation) {
      if (!(invocation.source() instanceof Player player)) {
        invocation.source().sendMessage(Component.text("Players only.", NamedTextColor.RED));
        return;
      }

      String[] args = invocation.arguments();
      if (authenticated.contains(player.getUniqueId())) {
        player.sendMessage(Component.text("You are already logged in.", NamedTextColor.YELLOW));
        return;
      }
      if (args.length != 1 || args[0].isBlank()) {
        player.sendMessage(Component.text("Usage: /login <password>", NamedTextColor.RED));
        return;
      }
      if (!accounts.exists(player.getUniqueId())) {
        player.sendMessage(Component.text("You are not registered. Use /register.", NamedTextColor.RED));
        return;
      }

      try {
        if (!accounts.verify(player.getUniqueId(), args[0])) {
          player.sendMessage(Component.text("Incorrect password.", NamedTextColor.RED));
          return;
        }
        authenticate(player);
      } catch (IOException | InvalidKeySpecException | NoSuchAlgorithmException e) {
        logger.error("Could not authenticate {}", player.getUniqueId(), e);
        player.sendMessage(Component.text("Login failed. Please try again.", NamedTextColor.RED));
      }
    }
  }

  private void authenticate(Player player) {
    authenticated.add(player.getUniqueId());
    player.sendMessage(Component.text("Authentication successful.", NamedTextColor.GREEN));
    RegisteredServer target = pendingServers.remove(player.getUniqueId());
    if (target == null) {
      target = proxy.getAllServers().stream().findFirst().orElse(null);
    }
    if (target != null) {
      player.createConnectionRequest(target).fireAndForget();
    } else {
      player.sendMessage(Component.text("No backend servers are available.", NamedTextColor.RED));
    }
  }
}
