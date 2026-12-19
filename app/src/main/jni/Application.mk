# The app runs these two programs as child processes: ssh (dropbear's client) and rsync.
APP_MODULES := ssh rsync
APP_PLATFORM := android-26
# dropbear calls getpass() without declaring it; recent clang treats that as an error.
APP_CFLAGS += -include $(abspath $(dir $(lastword $(MAKEFILE_LIST))))/compat.h
