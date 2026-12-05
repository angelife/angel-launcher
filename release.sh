#!/bin/bash
# Publish Angel Launcher dual-source release:
#  home   -> N1 box  http://192.168.1.6:8321/angel/ (also tailnet 100.101.171.93)
#  outside-> GitHub  angelife/angel-launcher (version.json on main + release asset)
# Usage: ./release.sh "release notes"
set -e
cd "$(dirname "$0")"
NOTES="${1:-更新}"
./build.sh
VC=$(grep -o 'versionCode="[0-9]*"' AndroidManifest.xml | grep -o '[0-9]*')
VN=$(grep -o 'versionName="[^"]*"' AndroidManifest.xml | cut -d'"' -f2)
SHA=$(sha256sum angel-launcher.apk | cut -d' ' -f1)
cat > version.json <<EOF
{"versionCode":$VC,"versionName":"$VN","sha256":"$SHA","notes":"$NOTES","urls":["http://192.168.1.6:8321/angel/angel-launcher.apk","http://100.101.171.93:8321/angel/angel-launcher.apk","https://github.com/angelife/angel-launcher/releases/download/v$VN/angel-launcher.apk"]}
EOF
echo "version.json: vc=$VC vn=$VN sha256=$SHA"
# N1 local source
~/workspace/bin/ssh-n1-ts 'mkdir -p /root/fleet-status/angel'
scp -F /dev/null -o ProxyCommand="python3 $HOME/workspace/bin/tsconnect.py %h %p" \
  -o StrictHostKeyChecking=accept-new -i "$HOME/.ssh/id_ed25519" -o IdentitiesOnly=yes \
  angel-launcher.apk version.json root@100.101.171.93:/root/fleet-status/angel/
~/workspace/bin/ssh-n1-ts 'curl -s http://192.168.1.6:8321/angel/version.json; echo'
echo "N1 published. GitHub: commit version.json to main + create release v$VN with angel-launcher.apk asset."
