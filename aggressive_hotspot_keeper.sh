#!/system/bin/sh

# Aggressive hotspot keeper - keeps WiFi AP active during calls
LOG="/data/local/tmp/hotspot_keeper.log"

log() {
    echo "[$(date +"%H:%M:%S")] $1" >> $LOG
}

# Clear old log
> $LOG
log "Aggressive hotspot keeper started"

# Store the tethering interface name
TETHER_IFACE=""

# Function to force enable hotspot
force_hotspot_on() {
    log "Force enabling hotspot..."

    # Method 1: Use connectivity service
    cmd connectivity tether wifi on 2>&1 | head -1 >> $LOG

    # Method 2: Use network management service
    service call connectivity 33 2>&1 >> /dev/null

    # Method 3: Direct interface manipulation
    if [ -n "$TETHER_IFACE" ]; then
        ifconfig $TETHER_IFACE up 2>&1 >> /dev/null
    fi

    log "Hotspot force-enable executed"
}

# Detect tethering interface
for iface in wlan0 ap0 softap0 wlan1; do
    if ifconfig $iface 2>/dev/null | grep -q "inet addr:192.168"; then
        TETHER_IFACE="$iface"
        log "Found tethering interface: $TETHER_IFACE"
        break
    fi
done

log "Starting monitoring loop..."

PREV_CALL_STATE="0"
HOTSPOT_LOCKED="false"

while true; do
    # Get current call state
    CALL_STATE=$(dumpsys telephony.registry 2>/dev/null | grep "mCallState" | head -1 | cut -d'=' -f2 | tr -d ' ')

    # If call state changed
    if [ "$CALL_STATE" != "$PREV_CALL_STATE" ]; then
        log "Call state changed: $PREV_CALL_STATE -> $CALL_STATE"
        PREV_CALL_STATE="$CALL_STATE"

        # If entering call (state = 2 = OFFHOOK)
        if [ "$CALL_STATE" = "2" ]; then
            log "CALL STARTED - Locking hotspot ON"
            HOTSPOT_LOCKED="true"
            force_hotspot_on
        # If exiting call (state = 0 = IDLE)
        elif [ "$CALL_STATE" = "0" ]; then
            log "CALL ENDED - Unlocking hotspot"
            HOTSPOT_LOCKED="false"
        fi
    fi

    # If hotspot is locked during call, continuously re-enable it
    if [ "$HOTSPOT_LOCKED" = "true" ]; then
        # Check if tethering interface is down
        if [ -n "$TETHER_IFACE" ]; then
            IFACE_STATUS=$(ifconfig $TETHER_IFACE 2>/dev/null | grep UP)
            if [ -z "$IFACE_STATUS" ]; then
                log "WARNING: Tethering interface DOWN during call - Re-enabling"
                force_hotspot_on
            fi
        fi
    fi

    # Check every 500ms for fast response
    sleep 0.5
done
