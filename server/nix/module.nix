# services.geode: the server, its database, the web page and the charts on one machine. Each is a unit of its own with a
# package of its own, so a switch starts anew only what has changed. The flake fills in the packages.
{
  config,
  lib,
  pkgs,
  ...
}:
let
  cfg = config.services.geode;
  inherit (lib)
    mkIf
    mkOption
    mkEnableOption
    types
    ;
  user = "geode"; # peer authentication maps this name to the role and the database
  reader = "geode_read";
  credentials = lib.filterAttrs (_: file: file != null) {
    token = cfg.tokenFile;
    hypixel-key = cfg.server.hypixel.keyFile;
  };
  part =
    what:
    mkOption {
      type = types.bool;
      default = cfg.enable;
      defaultText = "services.geode.enable";
      description = "Whether to run ${what}.";
    };
  package =
    what:
    mkOption {
      type = types.package;
      description = "The package of ${what}.";
    };
  address =
    default: description:
    mkOption {
      type = types.str;
      inherit default description;
    };
  hostOf = at: lib.concatStringsSep ":" (lib.init (lib.splitString ":" at));
  portOf = at: lib.last (lib.splitString ":" at);
  hardening = {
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
  serverUnit = {
    description = "Geode server";
    wantedBy = [ "multi-user.target" ];
    wants = [ "network-online.target" ];
    requires = [ "postgresql.target" ];
    after = [
      "network-online.target"
      "postgresql.target"
    ];
    unitConfig.X-StopOnRemoval = false; # NixOS leaves the old one to us
    path = [ cfg.database.package ]; # pg_dump
    environment = {
      GEODE_LISTEN_HOME = cfg.server.listen;
      GEODE_LISTEN_PLAYERS = cfg.server.players.listen;
      GEODE_PROXIES = toString cfg.server.players.proxies;
      GEODE_DB = "postgres:///${user}?host=/run/postgresql";
      GEODE_TOKEN_FILE = "%d/token";
      GEODE_COPIES = "%S/geode"; # of the database, each from before a change of its tables
      GOMEMLIMIT = "450MiB"; # below MemoryMax, so Go cleans up in time
    }
    // lib.optionalAttrs (cfg.server.players.address != null) {
      GEODE_ADDRESS = cfg.server.players.address;
      GEODE_BEHIND = cfg.server.players.behind;
    }
    // lib.optionalAttrs (cfg.server.hypixel.keyFile != null) {
      GEODE_HYPIXEL_KEY_FILE = "%d/hypixel-key";
    };
    serviceConfig = hardening // {
      ExecStart = lib.getExe cfg.server.package;
      User = user;
      Group = user;
      LoadCredential = lib.mapAttrsToList (name: file: "${name}:${toString file}") credentials;
      EnvironmentFile = lib.filter (file: file != null) [
        cfg.server.hypixel.playerFile
        cfg.server.players.file
      ];
      Type = "notify";
      WatchdogSec = 60;
      TimeoutStartSec = "15min"; # a copy of a large database takes its time
      Restart = "on-failure";
      RestartSec = 5;
      MemoryMax = "512M";
      StateDirectory = "geode";
      StateDirectoryMode = "0700";
      RuntimeDirectory = "geode"; # where the next one knocks
      RuntimeDirectoryPreserve = true;
      SyslogIdentifier = "geode-server";
      OOMPolicy = "continue"; # the jobs go first, and the server starts them again
    };
  };
in
{
  options.services.geode = {
    enable = mkEnableOption "all parts of the Geode server";
    tokenFile = mkOption {
      type = types.path;
      description = "File with the token of the mod, the page and Prometheus: 32 characters or more, not in the store.";
    };
    server = {
      enable = part "the server";
      package = package "the server";
      listen = address "127.0.0.1:8077" "Address and port for the owner's mod, web page and charts. Use one of the home network or the VPN.";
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
          description = "File with the line `GEODE_PLAYERS=\"<uuid> <uuid>\"`: who may sign in, or `all`. A second line, `GEODE_BANNED=\"<uuid>\"`, says who may not. It is not in the store.";
        };
        proxies = mkOption {
          type = types.listOf types.str;
          default = [ ];
          example = [ "127.0.0.1/32" ];
          description = "Networks of the proxies before it. Only they are believed when they say who calls. With a company such as Cloudflare before yours, its networks belong here too.";
        };
        behind = mkOption {
          type = types.strMatching "[A-Za-z0-9 .-]{0,40}";
          default = "";
          example = "Cloudflare";
          description = "The company that stands before it and can read all that the games send. The mod names it and asks the player before it says who they are.";
        };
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
    database = {
      enable = part "Postgres for the server";
      package = package "Postgres. Another main version needs a move of the data first";
    };
    web = {
      enable = part "the web page of the owner";
      package = package "the web page";
      proxy = package "Caddy, which serves the page";
      listen = address "127.0.0.1:8079" "Address and port for the page. Use one of the home network or the VPN.";
    };
    charts = {
      enable = part "Grafana and Prometheus with the charts of the owner";
      grafana = package "Grafana";
      plugins = mkOption {
        type = types.listOf types.package;
        description = "The data sources of Grafana.";
      };
      prometheus = package "Prometheus";
      passwordFile = mkOption {
        type = types.path;
        description = "File with the first password of the user admin. Later Grafana keeps its own. It is not in the store.";
      };
      keyFile = mkOption {
        type = types.path;
        description = "File with a long random text, with which Grafana locks its secrets. It is not in the store.";
      };
      listen = address "127.0.0.1:3000" "Address and port for Grafana. Use one of the home network or the VPN.";
    };
  };

  config = lib.mkMerge [
    (mkIf cfg.database.enable {
      services.postgresql = {
        enable = true;
        package = cfg.database.package;
        ensureDatabases = [ user ];
        ensureUsers = [
          {
            name = user;
            ensureDBOwnership = true;
            # It makes a role for each of its parts, and takes one when it connects.
            ensureClauses.createrole = true;
          }
          # For Grafana. The migration lets it read the views only.
          { name = reader; }
        ];
      };
    })

    (mkIf cfg.server.enable {
      assertions = [
        {
          assertion = cfg.server.players.address == null || cfg.server.players.proxies != [ ];
          message = "services.geode.server.players.proxies must name the proxy before the server, or all players count as one address and share its limits";
        }
      ];
      users.users.${user} = {
        isSystemUser = true;
        group = user;
      };
      users.groups.${user} = { };

      # Each version and each setting has a unit with a name of its own. So a switch starts the new one beside the old one,
      # which ends by itself when the new one is ready, and goes on when that never happens. See takeOver in update.go.
      systemd.services."geode-server-${
        builtins.substring 0 8 (builtins.hashString "sha256" (builtins.toJSON serverUnit))
      }" =
        serverUnit;
    })

    (mkIf cfg.web.enable {
      systemd.services.geode-web = {
        description = "Web page of the Geode server";
        wantedBy = [ "multi-user.target" ];
        after = [ "network.target" ];
        serviceConfig = hardening // {
          ExecStart = "${lib.getExe cfg.web.proxy} run --adapter caddyfile --config ${pkgs.writeText "geode-web" ''
            {
              admin off
              auto_https off
              persist_config off
            }
            http://:${portOf cfg.web.listen} {
              bind ${hostOf cfg.web.listen}
              # The page itself holds no data; it asks for the token.
              header {
                Content-Security-Policy "default-src 'self'; frame-ancestors 'none'"
                X-Content-Type-Options nosniff
                Referrer-Policy no-referrer
              }
              reverse_proxy /v1/* ${cfg.server.listen}
              root * ${cfg.web.package}
              file_server
            }
          ''}";
          DynamicUser = true;
          Restart = "on-failure";
          RestartSec = 5;
          MemoryMax = "128M";
        };
      };
    })

    (mkIf cfg.charts.enable {
      services.prometheus = {
        enable = true;
        package = cfg.charts.prometheus;
        listenAddress = "127.0.0.1";
        checkConfig = "syntax-only"; # the token is not there when it is built
        scrapeConfigs = [
          {
            job_name = "geode";
            authorization.credentials_file = "/run/credentials/prometheus.service/geode-token";
            static_configs = [ { targets = [ cfg.server.listen ]; } ];
          }
        ];
      };
      systemd.services.prometheus.serviceConfig.LoadCredential = [
        "geode-token:${toString cfg.tokenFile}"
      ];

      services.postgresql = mkIf cfg.database.enable {
        identMap = "geode-charts grafana ${reader}";
        authentication = "local ${user} ${reader} peer map=geode-charts";
      };
      services.grafana = {
        enable = true;
        package = cfg.charts.grafana;
        declarativePlugins = cfg.charts.plugins;
        settings = {
          analytics.reporting_enabled = false; # it would tell its maker how it is used
          server = {
            http_addr = hostOf cfg.charts.listen;
            http_port = lib.toInt (portOf cfg.charts.listen);
          };
          security = {
            admin_password = "$__file{/run/credentials/grafana.service/geode-password}";
            secret_key = "$__file{/run/credentials/grafana.service/geode-key}";
          };
        };
        provision = {
          enable = true;
          datasources.path = ../grafana/datasource.yaml;
          dashboards.settings.providers = [
            {
              name = "Geode";
              options.path = ../grafana/dashboards;
            }
          ];
        };
      };
      systemd.services.grafana = {
        environment = {
          GEODE_DB_HOST = "/run/postgresql";
          GEODE_DB_SSLMODE = "disable";
        };
        serviceConfig.LoadCredential = [
          "geode-password:${toString cfg.charts.passwordFile}"
          "geode-key:${toString cfg.charts.keyFile}"
        ];
      };
    })
  ];
}
