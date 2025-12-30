#!/system/bin/sh
# Keep WiFi hotspot active during calls
MODDIR=${0%/*}

# Wait for boot to complete
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 1
done

# Wait for system to stabilize
sleep 15

# Set properties to prevent hotspot from being disabled
setprop persist.tether.force_enable 1
setprop persist.sys.tether.enable 1

# Modify settings to keep hotspot always on during calls
settings put global airplane_mode_toggleable_radios "cell,nfc,wimax"
settings put global tethering_allowed true

# The key: Prevent Android from disabling tethering during calls
# This modifies the ConnectivityManager behavior
settings put global tether_dun_required 0

echo "[HotspotKeepAlive] Hotspot protection enabled" > /data/local/tmp/hotspot_keepalive.log
