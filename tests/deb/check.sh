#!/bin/bash
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive
source /etc/os-release
echo "Testing PicTsumu $1 on $PRETTY_NAME"
[[ "$ID" == "$2" && "$VERSION_ID" == "$3" ]]

# Install the actual package before any test tools can satisfy missing dependencies.
apt-get -o APT::Update::Error-Mode=any update
apt-get install -y --no-install-recommends /tmp/pictsumu.deb
apt-get check
if [[ "$(dpkg-deb -f /tmp/pictsumu.deb Package)" == pictsumu-nox ]]; then
    [[ "$(dpkg-query -W -f='${Version}' pictsumu-nox)" == "$1" ]]
    [[ "$(runuser -u nobody -- env HOME=/tmp XDG_DATA_HOME=/tmp/data picTsumuCli --version)" == "picTsumuCli version $1" ]]
    [[ ! -e /usr/lib/x86_64-linux-gnu/libX11.so.6 && ! -e /usr/lib/x86_64-linux-gnu/libGL.so.1 ]]
    renderer=/usr/lib/pictsumu-nox/pictsumu-renderer-cli
    libs=$(ldd "$renderer")
    echo "$libs"
    [[ "$libs" != *"not found"* ]]
    runuser -u nobody -- env HOME=/tmp XDG_DATA_HOME=/tmp/data picTsumuCli --optOut --inZip /reports/input.zip "/tmp/test output.png"
    cp "/tmp/test output.png" /reports/output.png
    exit 0
fi
app=/opt/pictsumu/bin/PicTsumu
renderer=/opt/pictsumu/lib/app/resources/pictsumu-renderer-cli
[[ "$(dpkg-query -W -f='${Version}' pictsumu)" == "$1" ]]
[[ "$("$app" --version)" == "$1" ]]
for executable in "$app" "$renderer"; do
    libs=$(ldd "$executable")
    echo "$libs"
    [[ "$libs" != *"not found"* ]]
done

apt-get install -y --no-install-recommends xvfb xauth fonts-dejavu-core python3-pil
install -d -o ubuntu -g ubuntu /suite/test-reports
trap 'cp -R /suite/test-reports/. /reports/' EXIT
runuser -u ubuntu -- python3 /suite/tests/integration/orientation_cli.py --renderer "$renderer"
runuser -u ubuntu -- xvfb-run -a -s '-screen 0 1280x800x24' \
    python3 /suite/tests/integration/desktop_save_formats.py --app "$app"
