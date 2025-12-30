#!/sbin/sh

##########################################################################################
# Install script for Hotspot During Calls module
##########################################################################################

# Set permissions
set_perm_recursive $MODPATH 0 0 0755 0644
set_perm $MODPATH/service.sh 0 0 0755

ui_print "- Installing Hotspot During Calls module"
ui_print "- This will keep WiFi hotspot active during voice calls"
ui_print "- Module installed successfully"
