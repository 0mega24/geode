# All parts on one machine, and a new version of one leaves the others running.
self:
{ lib, pkgs, ... }:
let
  token = "a-token-of-the-test-that-is-long-enough";
  password = "a password of the test";
  # Another path in the store, as a new version has. No links: Grafana loads no file that one leads out of its folder.
  renewed =
    package:
    pkgs.runCommand "renewed" { inherit (package) meta passthru; } ''
      cp -r ${package} $out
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
      virtualisation = {
        memorySize = 3072;
        cores = 4;
        # Grafana makes its own database at the first start: a minute on the disk of the test.
        fileSystems."/var/lib/grafana" = {
          fsType = "tmpfs";
          options = [ "mode=0777" ];
        };
      };
      services.geode = {
        enable = true;
        tokenFile = "${pkgs.writeText "token" token}";
        charts.passwordFile = "${pkgs.writeText "password" password}";
        charts.keyFile = "${pkgs.writeText "key" "a random text, but not in a test"}";
      };
      specialisation = new {
        geode-server.server.package = lib.mkForce (renewed parts.server.package);
        tables.server.package = lib.mkForce (
          parts.server.package.overrideAttrs {
            postPatch = "printf -- '-- +goose Up\nDELETE FROM tokens;\n' > migrations/99999_wrong.sql";
          }
        );
        geode-web.web.package = lib.mkForce (renewed parts.web.package);
        grafana.charts.grafana = lib.mkForce (renewed parts.charts.grafana);
      };
    };
  testScript = ''
    units = ["geode-server", "geode-web", "postgresql", "grafana", "prometheus"]
    for unit in units[1:]:
        machine.wait_for_unit(unit)
    for port in [8077, 8079, 3000, 9090]:
        machine.wait_for_open_port(port)

    machine.succeed("curl -sf 127.0.0.1:8079 | grep '<title>'")
    status = "curl -s -o /dev/null -w '%{http_code}' 127.0.0.1:8079/v1/goals"
    answers = [machine.succeed(status), machine.succeed(status + " -H 'Authorization: Bearer ${token}'")]
    assert answers == ["401", "200"], f"the page passes /v1 on, without a token and with one: {answers}"
    asked = "curl -s -u 'admin:${password}' 127.0.0.1:3000/api/datasources/uid/geode-postgres/health"
    machine.succeed(f"{asked} | grep '\"OK\"'")  # it reads the database
    machine.wait_until_succeeds("curl -sf '127.0.0.1:9090/api/v1/query?query=up' | grep '\"1\"'", timeout=90)



    def started():
        # The unit of the server has another name with each version.
        every = {unit: machine.succeed(f"systemctl show -P MainPID '{unit}*' --state=running") for unit in units}
        assert len(every["geode-server"].split()) == 1, f"one server: {every}"
        return every


    # Somebody asks the server all the time, and it always listens.
    machine.succeed("""
      cat > /tmp/asks <<'EOF'
      while sleep 0.01; do
        curl -s -o /dev/null 127.0.0.1:8077/healthz
        [ $? != 7 ] || echo refused >> /tmp/refused
      done
    EOF
      systemd-run --unit=asks bash /tmp/asks
    """)
    for part in ["geode-server", "geode-web", "grafana"]:
        for way in [f"/run/booted-system/specialisation/{part}", "/run/booted-system"]:
            before = started()
            machine.succeed(f"{way}/bin/switch-to-configuration test")
            if part == "geode-server":
                machine.wait_until_fails(f"test -e /proc/{before[part].strip()}", timeout=30)
            else:
                machine.wait_for_unit(part)
            after = started()
            anew = [unit for unit in units if before[unit] != after[unit]]
            assert anew == [part], f"a new {part} starts anew: {anew}"
            assert machine.succeed(status) == "401", "the server answers after the change"
            # It runs for a while before it gives up, so only an answer says that it is well.
            machine.wait_until_succeeds(f"{asked} | grep '\"OK\"'", timeout=120)
            assert after == started(), "all go on"
    machine.fail("test -e /tmp/refused")

    # A version with a wrong change of the tables, and the way back to the copy that it saved.
    def signed_in():
        return machine.succeed("sudo -u geode psql -Atc 'SELECT count(*) FROM tokens'").strip()


    machine.succeed("sudo -u geode psql -c \"INSERT INTO tokens VALUES (gen_random_uuid(), 'a', now())\"")
    before = started()["geode-server"].strip()
    machine.succeed("/run/booted-system/specialisation/tables/bin/switch-to-configuration test")
    machine.wait_until_fails(f"test -e /proc/{before}", timeout=30)
    assert signed_in() == "0", "the wrong change is there"
    machine.succeed(
        "systemctl stop 'geode-server-*'",
        "sudo -u postgres dropdb --force geode",  # Grafana holds a line
        "sudo -u postgres createdb --owner=geode geode",
        "sudo -u geode pg_restore --single-transaction --dbname=geode /var/lib/geode/tables-*.dump",
        "/run/booted-system/bin/switch-to-configuration test",
    )
    machine.wait_for_open_port(8077)
    assert signed_in() == "1", "all is back"
    machine.fail("sudo -u nobody ls /var/lib/geode")
  '';
}
