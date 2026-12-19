#!/usr/bin/env bash
set -eu
# Run from a clean build directory under MSYS2, with FFmpeg and codec SDKs alongside it.
common=(
 --disable-autodetect --disable-everything --disable-network --disable-doc --disable-debug
 --disable-avdevice --disable-ffplay --disable-hwaccels
 --enable-libmp3lame --enable-libopus --enable-libdav1d
 --enable-protocol=file,pipe
 --enable-demuxer=mov,matroska,avi,mpegts,mpegps,ogg,flac,wav,mp3,aac,gif,flv,apng,webp_anim
 --enable-muxer=mp4,ipod,matroska,mp3,opus,flac,gif,null
 --enable-decoder=h264,hevc,vp8,vp9,libdav1d,mpeg4,mpeg2video,h263,flv,gif,webp,apng,png,mjpeg
 --enable-decoder=aac,aac_latm,mp3,mp3float,opus,vorbis,flac,alac,ac3,eac3,dca,pcm_s16le,pcm_s24le,pcm_f32le
 --enable-encoder=aac,libmp3lame,libopus,flac,gif
 --enable-parser=h264,hevc,vp8,vp9,av1,mpeg4video,mpegvideo,aac,aac_latm,mpegaudio,opus,vorbis,flac,ac3,dca,gif
 --enable-bsf=aac_adtstoasc,extract_extradata,h264_mp4toannexb,hevc_mp4toannexb,av1_frame_merge,vp9_superframe,opus_metadata
 --enable-filter=scale,fps,split,palettegen,paletteuse,format,aformat,aresample,anull,null,trim,atrim,transpose,hflip,vflip,rotate
)
if [[ ${1:-win} == arm ]]; then
    sdk=$(cygpath -am ../arm)
    ndk=../android-ndk-r30/toolchains/llvm/prebuilt/windows-x86_64
    export PATH="$(cd "$ndk/bin" && pwd):$PATH"
    export PKG_CONFIG_LIBDIR="$sdk/lib/pkgconfig"
    sed -i "s|^prefix=/arm|prefix=$sdk|" ../arm/lib/pkgconfig/dav1d.pc
    ../ffmpeg-9.1/configure "${common[@]}" --enable-small --enable-shared --disable-static \
      --enable-cross-compile --target-os=android --arch=aarch64 --enable-pic --disable-symver --enable-zlib \
      --cc="clang --target=aarch64-linux-android31" --cxx="clang++ --target=aarch64-linux-android31" \
      --ar=llvm-ar --ranlib=llvm-ranlib --nm=llvm-nm --strip=llvm-strip --host-cc=gcc \
      --extra-cflags="-I$sdk/include" --extra-ldflags="-L$sdk/lib -Wl,-z,max-page-size=16384" \
      --pkg-config=pkg-config --pkg-config-flags=--static --extra-libs=-lm --prefix="$PWD/out"
    make -j12
    make install
    exit
fi
sdk=$(cygpath -am ../tool/ucrt64)
export PKG_CONFIG_LIBDIR="$sdk/lib/pkgconfig"
../ffmpeg-9.1/configure "${common[@]}" --enable-shared --disable-static --enable-small --target-os=mingw32 --arch=x86_64 \
 --extra-cflags="-I$sdk/include" --extra-ldflags="-L$sdk/lib" --prefix="$PWD/out"
make -j12
make install
cp ../tool/ucrt64/bin/lib{opus-0,mp3lame-0,dav1d-7,gcc_s_seh-1,mpg123-0,winpthread-1}.dll out/bin/
