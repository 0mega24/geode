{
  description = "Geode: a SkyBlock mod, its modpack and its server";
  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
  outputs =
    { nixpkgs, ... }:
    let
      each =
        f: nixpkgs.lib.genAttrs [ "x86_64-linux" "aarch64-linux" ] (s: f nixpkgs.legacyPackages.${s});
    in
    {
      packages = each (pkgs: {
        server = pkgs.callPackage ./server/nix/package.nix { };
      });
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
