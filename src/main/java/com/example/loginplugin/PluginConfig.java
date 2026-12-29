package com.example.loginplugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

final class PluginConfig {
  private final Path file;
  private String limboServer = "auth-limbo";
  private String destinationServer = "lobby";

  PluginConfig(Path file) {
    this.file = file;
  }

  void load() throws IOException {
    if (!Files.exists(file)) {
      Properties defaults = new Properties();
      defaults.setProperty("limbo-server", limboServer);
      defaults.setProperty("destination-server", destinationServer);
      try (OutputStream output =
          Files.newOutputStream(
              file,
              StandardOpenOption.CREATE,
              StandardOpenOption.TRUNCATE_EXISTING,
              StandardOpenOption.WRITE)) {
        defaults.store(output, "Velocity Login configuration");
      }
      return;
    }

    Properties properties = new Properties();
    try (InputStream input = Files.newInputStream(file)) {
      properties.load(input);
    }
    destinationServer =
        properties.getProperty("destination-server", destinationServer).trim();
    limboServer = properties.getProperty("limbo-server", limboServer).trim();
  }

  String limboServer() {
    return limboServer;
  }

  String destinationServer() {
    return destinationServer;
  }
}
