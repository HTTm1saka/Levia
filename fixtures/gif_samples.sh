#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Generate test-only videos in a fresh temporary directory.
work=$(mktemp -d) || exit 1
cd "$work" || exit 1
set -e
sample() { ffmpeg -loglevel error -y -f lavfi -i "$2" -c:v libx264 -preset ultrafast -threads 2 -pix_fmt yuv420p "$1.mp4"; }
sample static color=c=blue:s=400x240:r=24:d=2
sample motion testsrc2=s=800x480:r=30:d=4
sample small testsrc2=s=96x64:r=4:d=3
sample portrait testsrc2=s=240x420:r=15:d=3
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=s=320x240:r=24:d=3" -vf "select='if(lt(t,1),1,not(mod(n,3)))'" -fps_mode vfr -c:v libx264 vfr.mp4
sample noise "nullsrc=s=160x160:r=8:d=12,geq=random(1)*255:128:128"
sample high testsrc2=s=192x144:r=100:d=2
echo "$work"
