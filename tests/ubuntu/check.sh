#!/bin/bash
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive
source /etc/os-release
echo "Testing PicTsumu $1 on $PRETTY_NAME"
[[ "$VERSION_ID" == "$2" ]]

# Install the actual package before any test tools can satisfy missing dependencies.
apt-get -o APT::Update::Error-Mode=any update
apt-get install -y --no-install-recommends /tmp/pictsumu.deb
apt-get check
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
