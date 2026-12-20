# dropbearconvert, built from the dropbear submodule's sources: turns OpenSSH and PEM private keys
# into the format the bundled dropbear client reads, when a key is imported in the app.
LOCAL_PATH := $(call my-dir)/../dropbear
include $(CLEAR_VARS)

LOCAL_SRC_FILES := dropbearconvert.c keyimport.c \
dbutil.c buffer.c dbhelpers.c dss.c bignum.c \
signkey.c rsa.c dbrandom.c queue.c atomicio.c compat.c fake-rfc2553.c \
ltc_prng.c ecc.c ecdsa.c crypto_desc.c curve25519.c ed25519.c dbmalloc.c \
gensignkey.c gendss.c genrsa.c gened25519.c

LOCAL_STATIC_LIBRARIES := libtomcrypt libtommath
LOCAL_MODULE := dropbearconvert
LOCAL_C_INCLUDES += $(LOCAL_PATH)/libtommath
LOCAL_C_INCLUDES += $(LOCAL_PATH)/libtomcrypt/src/headers
LOCAL_CFLAGS += -DLOCALOPTIONS_H_EXISTS

include $(BUILD_EXECUTABLE)
