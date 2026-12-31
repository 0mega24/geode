# The server with the web page inside. The two hashes are placeholders until go.sum and pnpm-lock.yaml exist.
{
  lib,
  buildGoModule,
  nodejs,
  pnpm,
  pnpmConfigHook,
  fetchPnpmDeps,
}:
buildGoModule (finalAttrs: {
  pname = "geode-server";
  version = "0-unstable";
  src = lib.cleanSource ./..;
  vendorHash = lib.fakeHash;
  subPackages = [ "cmd/geode-server" ];

  pnpmRoot = "web";
  pnpmDeps = fetchPnpmDeps {
    inherit (finalAttrs) pname version src;
    inherit pnpm;
    sourceRoot = "${finalAttrs.src.name}/web";
    fetcherVersion = 3;
    hash = lib.fakeHash;
  };
  nativeBuildInputs = [
    nodejs
    pnpm
    pnpmConfigHook
  ];
  # The module fetch needs no Node.
  overrideModAttrs = _: {
    nativeBuildInputs = [ ];
    preBuild = "";
  };
  preBuild = ''
    pnpm --dir web build
  '';
  env.CGO_ENABLED = "0";

  meta = {
    description = "Home server of the Geode SkyBlock mod";
    mainProgram = "geode-server";
    platforms = lib.platforms.linux;
  };
})
