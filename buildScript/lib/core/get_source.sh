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
git checkout -f "$COMMIT_SING_BOX"
git apply "$SRC_ROOT/buildScript/patches/sing-box-reality.patch"
go get github.com/metacubex/utls@v1.9.0-alpha.1
go mod tidy
popd

####

if [ ! -d "libneko" ]; then
  git clone --no-checkout https://github.com/MatsuriDayo/libneko.git
fi
pushd libneko
git checkout -f "$COMMIT_LIBNEKO"
popd

####

popd

pushd libcore
go get github.com/metacubex/utls@v1.9.0-alpha.1
go mod tidy
popd
