# All parts on one machine, and a new version of one leaves the others running.
self:
{ lib, pkgs, ... }:
let
  token = "a-token-of-the-test-that-is-long-enough";
  # Another path in the store, as a new version has.
  renewed =
    package:
    pkgs.runCommand "renewed" { inherit (package) meta passthru; } ''
      cp -rs ${package} $out
    '';
in
{
  name = "geode-services";
  nodes.machine =
    { config, ... }:
    let
      parts = config.services.geode;
      new = lib.mapAttrs (_: geode: { configuration.services.geode = geode; });
    in
    {
      imports = [ self.nixosModules.default ];
      virtualisation.memorySize = 2048;
      services.geode = {
        enable = true;
        tokenFile = "${pkgs.writeText "token" token}";
      };
      specialisation = new {
        geode-server.server.package = lib.mkForce (renewed parts.server.package);
        geode-web.web.package = lib.mkForce (renewed parts.web.package);
        grafana.charts.grafana = lib.mkForce (renewed parts.charts.grafana);
      };
    };
  testScript = ''
    units = ["geode-server", "geode-web", "postgresql", "grafana", "prometheus"]
    for unit in units:
        machine.wait_for_unit(unit)
    for port in [8079, 3000, 9090]:
        machine.wait_for_open_port(port)

    machine.succeed("curl -sf 127.0.0.1:8079 | grep '<title>'")
    status = "curl -s -o /dev/null -w '%{http_code}' 127.0.0.1:8079/v1/prices"
    assert machine.succeed(status) == "401", "the page passes /v1 on, without a token"
    assert machine.succeed(status + " -H 'Authorization: Bearer ${token}'") == "200", "and with one"
    first = "admin"  # both name and password, until the owner changes them
    machine.succeed(f"curl -sf -u {first}:{first} 127.0.0.1:3000/api/datasources/uid/geode-postgres/health | grep OK")
    machine.wait_until_succeeds("curl -sf '127.0.0.1:9090/api/v1/query?query=up' | grep '\"1\"'", timeout=90)


    def started():
        return {unit: machine.succeed(f"systemctl show -P InvocationID {unit}") for unit in units}


    for part in ["geode-server", "geode-web", "grafana"]:
        before = started()
        machine.succeed(f"/run/booted-system/specialisation/{part}/bin/switch-to-configuration test")
        machine.wait_for_unit(part)
        after = started()
        anew = [unit for unit in units if before[unit] != after[unit]]
        assert anew == [part], f"a new {part} starts anew: {anew}"
        machine.succeed("/run/booted-system/bin/switch-to-configuration test")
  '';
}
