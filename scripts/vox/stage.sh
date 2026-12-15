#!/bin/sh
# Run as root on X17U, with the tested dot-s3-test directory as argument.
set -eu
umask 077
cd "$1"
dest=/data/user/0/chat.schildi.revenge.debug/no_backup/vox-p6
uid=$(stat -c %u "$(dirname "$dest")")
test "$uid" -gt 10000
test ! -e "$dest"
tmp="$dest.tmp"
mkdir "$tmp"
mkdir -p "$tmp/r2/run" "$tmp/r2/q4store-v1" "$tmp/r2/mellow"
cp selective-q4.tmod q4.voice w8.spv elect.spv "$tmp/"
cp r2/*.spv "$tmp/r2/"
cp r2/mellow/residual6.tmod "$tmp/r2/mellow/"
echo "d87f24a05b49194e9b88e77c948a60228fe9179f1d8c7bbc5a7f13c3ea4646e7  $tmp/r2/mellow/residual6.tmod" | sha256sum -c -
cmp selective-q4.tmod "$tmp/selective-q4.tmod"
chown -R "$uid:$uid" "$tmp"
restorecon -RF "$tmp"
mv "$tmp" "$dest"
ls -Zd "$dest"
