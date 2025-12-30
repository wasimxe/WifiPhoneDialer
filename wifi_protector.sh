#!/system/bin/sh

# WiFi Hotspot Protector - Keeps hotspot alive at all costs
LOG="/data/local/tmp/wifi_protector.log"

log() {
    echo "[$(date +"%H:%M:%S")] $1" >> $LOG
}

# Clear old log
> $LOG
log "WiFi Hotspot Protector started - AGGRESSIVE MODE"

# Find tethering interface
TETHER_IFACE=""
for iface in wlan0 ap0 softap0 wlan1; do
    if ifconfig $iface 2>/dev/null | grep -q "inet addr:192.168"; then
        TETHER_IFACE="$iface"
        log "Found tethering interface: $TETHER_IFACE"
        break
    fi
done

if [ -z "$TETHER_IFACE" ]; then
    log "ERROR: No tethering interface found!"
    exit 1
fi

# Get the expected IP address
EXPECTED_IP=$(ifconfig $TETHER_IFACE 2>/dev/null | grep "inet addr" | awk '{print $2}' | cut -d: -f2)
log "Expected IP: $EXPECTED_IP"

log "Starting AGGRESSIVE protection loop..."

LOOP_COUNT=0
FORCE_COUNT=0

while true; do
    LOOP_COUNT=$((LOOP_COUNT + 1))

    # Check interface status
    IFACE_UP=$(ifconfig $TETHER_IFACE 2>/dev/null | grep -c "UP")
    IFACE_RUNNING=$(ifconfig $TETHER_IFACE 2>/dev/null | grep -c "RUNNING")
    CURRENT_IP=$(ifconfig $TETHER_IFACE 2>/dev/null | grep "inet addr" | awk '{print $2}' | cut -d: -f2)

    # If interface is down OR IP changed OR not running
    if [ "$IFACE_UP" = "0" ] || [ "$IFACE_RUNNING" = "0" ] || [ "$CURRENT_IP" != "$EXPECTED_IP" ]; then
        log "!!! HOTSPOT DISRUPTED - UP:$IFACE_UP RUNNING:$IFACE_RUNNING IP:$CURRENT_IP (expected:$EXPECTED_IP)"
        log "!!! FORCING HOTSPOT BACK ON NOW"

        # Force interface up
        ifconfig $TETHER_IFACE up 2>&1 >> $LOG

        # Force tethering on
        cmd connectivity tether wifi on 2>&1 >> $LOG

        # Alternative method
        svc wifi enable 2>&1 >> /dev/null

        FORCE_COUNT=$((FORCE_COUNT + 1))
        log "!!! Force attempt #$FORCE_COUNT completed"

        # Wait a bit before checking again
        sleep 0.1
    fi

    # Log status every 5 seconds
    if [ $((LOOP_COUNT % 50)) -eq 0 ]; then
        log "Status: Loop $LOOP_COUNT, Forced $FORCE_COUNT times, UP:$IFACE_UP RUNNING:$IFACE_RUNNING IP:$CURRENT_IP"
    fi

    # Check every 100ms (10 times per second) for ultra-fast response
    sleep 0.1
done
