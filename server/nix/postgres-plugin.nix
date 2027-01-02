# The data source of the charts. Grafana has it no longer inside and would fetch its newest at each start.
{ grafanaPlugin }:
let
  version = "14.1.0";
  from =
    arch:
    "https://grafana.com/api/plugins/grafana-postgresql-datasource/versions/${version}/download?os=linux&arch=${arch}";
in
grafanaPlugin {
  pname = "grafana-postgresql-datasource";
  inherit version;
  packages = {
    linux-amd64 = {
      url = from "amd64";
      hash = "sha256-fBr81VC6GIe9XebTBnTjznzNRSw5Y54kiNuaU7NNnSc=";
    };
    linux-arm64 = {
      url = from "arm64";
      hash = "sha256-9aIHqkC1FrJe4H0PFZhu7flZScmHdrjwVsqZaLkKkU8=";
    };
  };
}
