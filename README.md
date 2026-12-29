# Velocity Login

A Velocity 4.0.0+ plugin that keeps players in the proxy until they register or log in.

## Commands

- `/register <password> <confirm-password>` (alias `/reg`)
- `/login <password>` (aliases `/log`, `/l`)

Passwords are stored as PBKDF2-HMAC-SHA256 hashes in the plugin data directory.
Players can only connect to backend servers after successful authentication.
Unauthenticated players receive a reminder every 3 seconds: unregistered players are told to use `/register`, while registered players are told to use `/login`.

## Build

```bash
mvn clean package
```

The plugin JAR is created in `target/velocity-login-plugin-1.0.0.jar`.