#!/usr/bin/env bash
set -eu
export PATH="$PWD/venv/Scripts:$PWD/android-ndk-r30/toolchains/llvm/prebuilt/windows-x86_64/bin:$PATH"
sdk=$(cygpath -am ./arm)
target=aarch64-linux-android31
export CC="clang --target=$target" CXX="clang++ --target=$target" AR=llvm-ar RANLIB=llvm-ranlib STRIP=llvm-strip
cat >arm.ini <<EOF
[binaries]
c = ['clang', '--target=$target']
ar = 'llvm-ar'
strip = 'llvm-strip'
[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'
EOF
MSYS2_ARG_CONV_EXCL="*" meson setup d-build dav1d-1.5.3 --cross-file arm.ini --prefix=/arm --libdir=lib --default-library=static --buildtype=release -Denable_tools=false -Denable_tests=false -Denable_examples=false
meson install -C d-build --destdir "$(cygpath -am .)"
cmake -S opus-1.6.1 -B o-build -G Ninja -DCMAKE_SYSTEM_NAME=Generic -DCMAKE_SYSTEM_PROCESSOR=aarch64 -DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$sdk" -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DOPUS_BUILD_PROGRAMS=OFF -DOPUS_BUILD_TESTING=OFF
cmake --build o-build -j 6
cmake --install o-build
cd lame-3.100
./configure --host=aarch64-linux --disable-frontend --disable-shared --enable-static --with-pic --prefix="$(cd ../arm && pwd)" --disable-decoder
make -j6
make install
