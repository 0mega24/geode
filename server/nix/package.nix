# The server with the web page inside. A change of go.sum or pnpm-lock.yaml needs its hash here.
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
  vendorHash = "sha256-qDPcP9c/iuRsXDMKUQ+DTaTXSy0lNoiTfQielS1zONc=";
  subPackages = [ "cmd/geode-server" ];

  pnpmRoot = "web";
  pnpmDeps = fetchPnpmDeps {
    inherit (finalAttrs) pname version src;
    inherit pnpm;
    sourceRoot = "${finalAttrs.src.name}/web";
    fetcherVersion = 4;
    hash = "sha256-rQa6AjNTp4cANyhHte4j4R2pFl0iDzYHikJavwXqhsg=";
  };
  nativeBuildInputs = [
    nodejs
    pnpm
    pnpmConfigHook
  ];
  # The module fetch needs no Node.
  overrideModAttrs = _: old: {
    nativeBuildInputs = lib.subtractLists [
      nodejs
      pnpm
      pnpmConfigHook
    ] old.nativeBuildInputs;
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
