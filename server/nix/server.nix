# The server without the web page. A change of go.sum needs its hash here.
{ lib, buildGoModule }:
let
  inherit (lib) fileset;
  # Only what gets into the program, so a changed test, page or chart is no new server.
  isCode = file: file.hasExt "sql" || (file.hasExt "go" && !lib.hasSuffix "_test.go" file.name);
in
buildGoModule {
  pname = "geode-server";
  version = "0-unstable";
  src = fileset.toSource {
    root = ./..;
    fileset = fileset.unions [
      ../go.mod
      ../go.sum
      ../schema/facts.json
      (fileset.fileFilter isCode ../cmd)
      (fileset.fileFilter isCode ../internal)
      (fileset.fileFilter isCode ../migrations)
      (fileset.fileFilter isCode ../schema)
    ];
  };
  vendorHash = "sha256-7ID1I8TesS1S2BtzkswgBblnVMFXEQnmDhY/liSS408=";
  subPackages = [ "cmd/geode-server" ];
  env.CGO_ENABLED = "0";

  meta = {
    description = "Server of the Geode SkyBlock mod";
    mainProgram = "geode-server";
    platforms = lib.platforms.linux;
  };
}
