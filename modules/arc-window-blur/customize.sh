SKIPUNZIP=0

ui_print "- Installing arc: Window Blur"
if [ ! -f "$MODPATH/system.prop" ]; then
  unzip -o "$ZIPFILE" "system.prop" -d "$MODPATH" >&2
fi
[ -f "$MODPATH/system.prop" ] || abort "! Failed to extract system.prop"
ui_print "- Enabling ro.surface_flinger.supports_background_blur=1"
set_perm_recursive "$MODPATH" 0 0 0755 0644
ui_print "- Done. Reboot to apply system blur property."
