package com.example.loginplugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import java.util.Properties;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class AccountStore {
  private static final int ITERATIONS = 210_000;
  private static final int KEY_LENGTH = 256;
  private static final int SALT_LENGTH = 16;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final Path directory;

  AccountStore(Path directory) {
    this.directory = directory;
  }

  void load() throws IOException {
    Files.createDirectories(directory);
  }

  boolean exists(UUID playerId) {
    return Files.isRegularFile(accountFile(playerId));
  }

  void create(UUID playerId, String password)
      throws IOException, InvalidKeySpecException, NoSuchAlgorithmException {
    byte[] salt = new byte[SALT_LENGTH];
    RANDOM.nextBytes(salt);
    byte[] hash = hash(password, salt);

    Properties properties = new Properties();
    properties.setProperty("salt", Base64.getEncoder().encodeToString(salt));
    properties.setProperty("hash", Base64.getEncoder().encodeToString(hash));

    Path target = accountFile(playerId);
    Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
    try (OutputStream output =
        Files.newOutputStream(
            temporary,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE)) {
      properties.store(output, null);
    }
    Files.move(
        temporary,
        target,
        StandardCopyOption.REPLACE_EXISTING,
        StandardCopyOption.ATOMIC_MOVE);
  }

  boolean verify(UUID playerId, String password)
      throws IOException, InvalidKeySpecException, NoSuchAlgorithmException {
    Properties properties = new Properties();
    try (InputStream input = Files.newInputStream(accountFile(playerId))) {
      properties.load(input);
    }

    byte[] salt =
        Base64.getDecoder().decode(properties.getProperty("salt", ""));
    byte[] expected =
        Base64.getDecoder().decode(properties.getProperty("hash", ""));
    if (salt.length != SALT_LENGTH || expected.length != KEY_LENGTH / 8) {
      return false;
    }
    return MessageDigest.isEqual(expected, hash(password, salt));
  }

  private static byte[] hash(String password, byte[] salt)
      throws InvalidKeySpecException, NoSuchAlgorithmException {
    PBEKeySpec spec =
        new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH);
    try {
      SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
      return factory.generateSecret(spec).getEncoded();
    } finally {
      spec.clearPassword();
    }
  }

  private Path accountFile(UUID playerId) {
    return directory.resolve(playerId + ".properties");
  }
}
