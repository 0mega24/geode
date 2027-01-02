{
  description = "Geode: a SkyBlock mod, its modpack and its server";
  # One for each service of the server, so that `nix flake update nixpkgs-charts` leaves the others as they are.
  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    nixpkgs-server.url = "github:NixOS/nixpkgs/nixos-unstable";
    nixpkgs-web.url = "github:NixOS/nixpkgs/nixos-unstable";
    nixpkgs-db.url = "github:NixOS/nixpkgs/nixos-unstable";
    nixpkgs-charts.url = "github:NixOS/nixpkgs/nixos-unstable";
  };
  outputs =
    { self, nixpkgs, ... }@inputs:
    let
      each =
        f: nixpkgs.lib.genAttrs [ "x86_64-linux" "aarch64-linux" ] (s: f nixpkgs.legacyPackages.${s});
      from = name: pkgs: inputs."nixpkgs-${name}".legacyPackages.${pkgs.stdenv.hostPlatform.system};
    in
    {
      packages = each (pkgs: {
        server = (from "server" pkgs).callPackage ./server/nix/server.nix { };
        web = (from "web" pkgs).callPackage ./server/nix/web.nix { };
      });
      nixosModules.default =
        { lib, pkgs, ... }:
        {
          imports = [ ./server/nix/module.nix ];
          services.geode = lib.mapAttrs (_: lib.mapAttrs (_: lib.mkDefault)) {
            server.package = self.packages.${pkgs.stdenv.hostPlatform.system}.server;
            web.package = self.packages.${pkgs.stdenv.hostPlatform.system}.web;
            web.proxy = (from "web" pkgs).caddy;
            database.package = (from "db" pkgs).postgresql_17;
            charts.grafana = (from "charts" pkgs).grafana;
            charts.plugins = with (from "charts" pkgs).grafanaPlugins; [
              ((from "charts" pkgs).callPackage ./server/nix/postgres-plugin.nix { inherit grafanaPlugin; })
              prometheus
            ];
            charts.prometheus = (from "charts" pkgs).prometheus;
          };
        };
      checks.x86_64-linux.services = nixpkgs.legacyPackages.x86_64-linux.testers.runNixOSTest (
        import ./server/nix/test.nix self
      );
      devShells = each (
        pkgs:
        let
          # Minecraft loads these at run time, and NixOS has no global library path.
          game = with pkgs; [
            libGL
            vulkan-loader
            glfw3-minecraft
            sdl3
            openal
            libpulseaudio
            pipewire
            udev
            wayland
            libxkbcommon
            libx11
            libxcursor
            libxext
            libxrandr
            libxxf86vm
            libxi
            flite
            stdenv.cc.cc.lib
          ];
        in
        {
          # The server in server/ needs none of the game.
          server = pkgs.mkShell {
            packages = with pkgs; [
              go
              golangci-lint
              sqlc
              nodejs
              pnpm
              biome
              (from "db" pkgs).postgresql_17.out # pg_dump, as on the real machine
            ];
          };
          default = pkgs.mkShell {
            packages = with pkgs; [
              jdk25
              gradle_9
              ktlint
              detekt
              pmd
              google-java-format
              shellcheck
              ruff
              nixfmt
              python3
              actionlint
              packwiz
              typos
              gitleaks
            ];
            JAVA_HOME = "${pkgs.jdk25}/lib/openjdk";
            GAME_LIBS = pkgs.lib.makeLibraryPath game;
          };
        }
      );
    };
}
