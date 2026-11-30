#!/bin/bash
set -e

source "buildScript/init/env.sh"
ENV_NB4A=1
source "buildScript/lib/core/get_source_env.sh"
pushd ..

####

if [ ! -d "sing-box" ]; then
  git clone --no-checkout https://github.com/MatsuriDayo/sing-box.git
fi
pushd sing-box
echo ">> checkout sing-box $COMMIT_SING_BOX"
git checkout -f "$COMMIT_SING_BOX"
echo ">> apply sing-box-reality.patch"
git apply "$SRC_ROOT/buildScript/patches/sing-box-reality.patch"
echo ">> update sing-box utls"
go get github.com/metacubex/utls@v1.9.0-alpha.1
popd

####

if [ ! -d "libneko" ]; then
  git clone --no-checkout https://github.com/MatsuriDayo/libneko.git
fi
pushd libneko
echo ">> checkout libneko $COMMIT_LIBNEKO"
git checkout -f "$COMMIT_LIBNEKO"
popd

####

popd

pushd libcore
echo ">> update libcore utls"
go get github.com/metacubex/utls@v1.9.0-alpha.1
popd
