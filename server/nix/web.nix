# The web page: plain files. A change of pnpm-lock.yaml needs its hash here.
{
  lib,
  stdenvNoCC,
  nodejs,
  pnpm,
  pnpmConfigHook,
  fetchPnpmDeps,
}:
stdenvNoCC.mkDerivation (finalAttrs: {
  pname = "geode-web";
  version = "0-unstable";
  src = lib.fileset.toSource {
    root = ../web;
    fileset = lib.fileset.unions [
      ../web/index.html
      ../web/package.json
      ../web/pnpm-lock.yaml
      ../web/src
      ../web/tsconfig.json
      ../web/vite.config.ts
    ];
  };
  pnpmDeps = fetchPnpmDeps {
    inherit (finalAttrs) pname version src;
    inherit pnpm;
    fetcherVersion = 4;
    hash = "sha256-rQa6AjNTp4cANyhHte4j4R2pFl0iDzYHikJavwXqhsg=";
  };
  nativeBuildInputs = [
    nodejs
    pnpm
    pnpmConfigHook
  ];
  buildPhase = ''
    runHook preBuild
    pnpm build
    runHook postBuild
  '';
  installPhase = ''
    runHook preInstall
    cp -r dist $out
    runHook postInstall
  '';

  meta = {
    description = "Web page of the Geode server";
    platforms = lib.platforms.linux;
  };
})
