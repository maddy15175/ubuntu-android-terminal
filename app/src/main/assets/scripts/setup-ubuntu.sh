#!/bin/sh
# Ubuntu 24.04 LTS (ARM64) bootstrap script for Ubuntu Android Terminal
set -e

ROOTFS="${UBUNTU_ROOTFS:-$HOME/ubuntu-rootfs}"
UBUNTU_URL="https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.1-base-arm64.tar.gz"
ARCHIVE="$ROOTFS/ubuntu-base.tar.gz"

echo "=== Ubuntu Android Terminal Setup ==="
echo "Target directory: $ROOTFS"
mkdir -p "$ROOTFS"

if [ ! -f "$ROOTFS/bin/bash" ]; then
    echo "Downloading Ubuntu 24.04 LTS base rootfs (arm64)..."
    if command -v curl >/dev/null 2>&1; then
        curl -L -o "$ARCHIVE" "$UBUNTU_URL"
    elif command -v wget >/dev/null 2>&1; then
        wget -O "$ARCHIVE" "$UBUNTU_URL"
    else
        echo "Error: curl or wget is required to download Ubuntu rootfs."
        exit 1
    fi

    echo "Extracting rootfs..."
    tar -xzf "$ARCHIVE" -C "$ROOTFS" --exclude='dev/*' || true
    rm -f "$ARCHIVE"
fi

echo "Configuring DNS..."
mkdir -p "$ROOTFS/etc"
cat > "$ROOTFS/etc/resolv.conf" <<EOF
nameserver 8.8.8.8
nameserver 1.1.1.1
EOF

echo "Setup complete! Tap 'Start Shell' to enter Ubuntu."
