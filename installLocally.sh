#!/bin/sh

set -e

./gradlew :maestro-cli:installDist

mkdir -p ~/.maestro

rm -rf ~/.maestro/bin
rm -rf ~/.maestro/lib

cp -r ./maestro-cli/build/install/maestro/bin ~/.maestro/bin
cp -r ./maestro-cli/build/install/maestro/lib ~/.maestro/lib
