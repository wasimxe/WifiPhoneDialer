#!/system/bin/sh

# Connectivity Enforcer - Monitors actual connectivity and forces data to flow
LOG="/data/local/tmp/connectivity_enforcer.log"

log() {
    echo "[$(date +"%H:%M:%S")] $1" >> $LOG
}

> $LOG
log "Connectivity Enforcer started - Testing actual data flow"

# Find tethering interface
TETHER_IFACE="wlan0"
log "Monitoring interface: $TETHER_IFACE"

# Test connectivity target
PING_TARGET="8.8.8.8"
log "Ping target: $PING_TARGET"

log "Starting monitoring loop..."

LOOP_COUNT=0
PING_FAIL_COUNT=0
RESTORE_ATTEMPTS=0
LAST_PING_OK="yes"

while true; do
    LOOP_COUNT=$((LOOP_COUNT + 1))

    # Test actual connectivity with ping
    ping -c 1 -W 1 $PING_TARGET > /dev/null 2>&1
    PING_RESULT=$?

    if [ $PING_RESULT -ne 0 ]; then
        # Ping failed - connectivity is DOWN
        PING_FAIL_COUNT=$((PING_FAIL_COUNT + 1))

        if [ "$LAST_PING_OK" = "yes" ]; then
            log "!!! CONNECTIVITY LOST - Ping to $PING_TARGET FAILED"
            LAST_PING_OK="no"
        fi

        # Try to restore connectivity aggressively
        log "!!! ATTEMPTING RESTORE #$RESTORE_ATTEMPTS"

        # Method 1: Force interface up
        ifconfig $TETHER_IFACE up 2>&1 >> $LOG

        # Method 2: Force tethering on
        cmd connectivity tether wifi on 2>&1 >> $LOG

        # Method 3: Force mobile data on (might help routing)
        svc data enable 2>&1 >> /dev/null

        # Method 4: Restart network
        # WARNING: This might disconnect briefly
        # ifconfig $TETHER_IFACE down 2>&1 >> /dev/null
        # sleep 0.1
        # ifconfig $TETHER_IFACE up 2>&1 >> /dev/null

        RESTORE_ATTEMPTS=$((RESTORE_ATTEMPTS + 1))

        # Check immediately after restore attempt
        sleep 0.5
        ping -c 1 -W 1 $PING_TARGET > /dev/null 2>&1
        if [ $? -eq 0 ]; then
            log "!!! CONNECTIVITY RESTORED after attempt #$RESTORE_ATTEMPTS"
            LAST_PING_OK="yes"
            PING_FAIL_COUNT=0
        fi

    else
        # Ping succeeded - connectivity is OK
        if [ "$LAST_PING_OK" = "no" ]; then
            log "!!! CONNECTIVITY RECOVERED (after $PING_FAIL_COUNT failures)"
            LAST_PING_OK="yes"
            PING_FAIL_COUNT=0
        fi
    fi

    # Log status every 10 iterations
    if [ $((LOOP_COUNT % 10)) -eq 0 ]; then
        if [ $PING_RESULT -eq 0 ]; then
            log "Status: Loop $LOOP_COUNT, Connectivity OK, Restored $RESTORE_ATTEMPTS times"
        else
            log "Status: Loop $LOOP_COUNT, Connectivity DOWN (failed $PING_FAIL_COUNT), Restore attempts $RESTORE_ATTEMPTS"
        fi
    fi

    # Check every second
    sleep 1
done
