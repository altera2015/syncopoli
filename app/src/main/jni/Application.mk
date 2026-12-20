# The app runs these programs as child processes: ssh (dropbear's client), rsync, and
# dropbearconvert to turn imported OpenSSH/PEM keys into dropbear's format.
APP_MODULES := ssh rsync dropbearconvert
APP_PLATFORM := android-26
# dropbear calls getpass() without declaring it; recent clang treats that as an error.
APP_CFLAGS += -include $(abspath $(dir $(lastword $(MAKEFILE_LIST))))/compat.h
