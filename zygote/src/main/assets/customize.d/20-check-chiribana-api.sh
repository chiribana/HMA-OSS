#!/system/bin/sh

# Chiribana API dependency
CHIRIBANA_API_DIR=/data/adb/modules/chiribana_api
if [ ! -f "$CHIRIBANA_API_DIR/module.prop" ] || \
   ! grep -q '^id=chiribana_api$' "$CHIRIBANA_API_DIR/module.prop" || \
   [ ! -f "$CHIRIBANA_API_DIR/bin/chiribana-api" ]; then
    ui_print "! Chiribana API is not installed"
    abort "! Install Chiribana API before installing this module"
fi
