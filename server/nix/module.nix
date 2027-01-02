# services.geode-server: the server with a Postgres on the same machine, over the socket and without a password.
{
  config,
  lib,
  pkgs,
  ...
}:
let
  cfg = config.services.geode-server;
  inherit (lib) mkOption mkEnableOption types;
  user = "geode"; # peer authentication maps this name to the role and the database
  credentials = lib.filterAttrs (_: file: file != null) {
    token = cfg.tokenFile;
    hypixel-key = cfg.hypixel.keyFile;
  };
in
{
  options.services.geode-server = {
    enable = mkEnableOption "the home server of the Geode SkyBlock mod";
    package = mkOption {
      type = types.package;
      default = pkgs.callPackage ./package.nix { };
      description = "The server.";
    };
    listen = mkOption {
      type = types.str;
      default = "127.0.0.1:8077";
      description = "Address and port for the owner's mod, page and charts. Use one of the home network or the VPN.";
    };
    players = {
      listen = mkOption {
        type = types.str;
        default = "127.0.0.1:8078";
        description = "Address and port for the games of players. A reverse proxy goes before it; the server speaks no TLS.";
      };
      address = mkOption {
        type = types.nullOr types.str;
        default = null;
        example = "geode.example";
        description = "The name that the games dial. Without it no players come together.";
      };
      file = mkOption {
        type = types.nullOr types.path;
        default = null;
        description = "File with one line, `GEODE_PLAYERS=\"<uuid> <uuid>\"`: who may sign in. It is not in the store.";
      };
      proxies = mkOption {
        type = types.listOf types.str;
        default = [ ];
        example = [ "127.0.0.1/32" ];
        description = "Networks of the proxies before it. Only they are believed when they say who calls.";
      };
    };
    tokenFile = mkOption {
      type = types.path;
      description = "File with the token of the mod, the page and Prometheus: 32 characters or more, not in the store.";
    };
    hypixel = {
      keyFile = mkOption {
        type = types.nullOr types.path;
        default = null;
        description = "File with the Hypixel API key. Without it no profile is pulled.";
      };
      playerFile = mkOption {
        type = types.nullOr types.path;
        default = null;
        description = "File with one line, `GEODE_PLAYER_UUID=<uuid>`, so the account is not in the store.";
      };
    };
  };

  config = lib.mkIf cfg.enable {
    services.postgresql = {
      enable = true;
      ensureDatabases = [ user ];
      ensureUsers = [
        {
          name = user;
          ensureDBOwnership = true;
          # It makes a role for each of its parts, and takes one when it connects.
          ensureClauses.createrole = true;
        }
        # For Grafana. The migration lets it read the views only. How it logs in from another machine is a
        # matter of that network and stands in the fleet config.
        { name = "geode_read"; }
      ];
    };

    users.users.${user} = {
      isSystemUser = true;
      group = user;
    };
    users.groups.${user} = { };

    systemd.services.geode-server = {
      description = "Geode home server";
      wantedBy = [ "multi-user.target" ];
      wants = [ "network-online.target" ];
      requires = [ "postgresql.target" ];
      after = [
        "network-online.target"
        "postgresql.target"
      ];
      environment = {
        GEODE_LISTEN_HOME = cfg.listen;
        GEODE_LISTEN_PLAYERS = cfg.players.listen;
        GEODE_PROXIES = toString cfg.players.proxies;
        GEODE_DB = "postgres:///${user}?host=/run/postgresql";
        GEODE_TOKEN_FILE = "%d/token";
        GOMEMLIMIT = "450MiB"; # below MemoryMax, so Go cleans up in time
      }
      // lib.optionalAttrs (cfg.players.address != null) { GEODE_ADDRESS = cfg.players.address; }
      // lib.optionalAttrs (cfg.hypixel.keyFile != null) { GEODE_HYPIXEL_KEY_FILE = "%d/hypixel-key"; };
      serviceConfig = {
        ExecStart = lib.getExe cfg.package;
        User = user;
        Group = user;
        LoadCredential = lib.mapAttrsToList (name: file: "${name}:${toString file}") credentials;
        EnvironmentFile = lib.filter (file: file != null) [
          cfg.hypixel.playerFile
          cfg.players.file
        ];
        Type = "notify";
        WatchdogSec = 60;
        Restart = "on-failure";
        RestartSec = 5;
        MemoryMax = "512M";
        OOMPolicy = "continue"; # the jobs go first, and the server starts them again
        CapabilityBoundingSet = "";
        LockPersonality = true;
        NoNewPrivileges = true;
        PrivateDevices = true;
        PrivateTmp = true;
        ProtectClock = true;
        ProtectControlGroups = true;
        ProtectHome = true;
        ProtectKernelLogs = true;
        ProtectKernelModules = true;
        ProtectKernelTunables = true;
        ProtectSystem = "strict";
        RestrictAddressFamilies = [
          "AF_INET"
          "AF_INET6"
          "AF_UNIX"
        ];
        RestrictNamespaces = true;
        SystemCallArchitectures = "native";
        SystemCallFilter = [ "@system-service" ];
      };
    };
  };
}
