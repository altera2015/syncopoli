/* Dropbear build options for Syncopoli++ (Android). */

/* The app uses only the client (dbclient) and dropbearconvert. */
#define DROPBEAR_SVR_PASSWORD_AUTH 0

/* Password login: the app passes the password in DROPBEAR_PASSWORD, which Dropbear reads
 * before it would prompt. Android's libc has no getpass(), so prompting just gives up. */
#define DROPBEAR_CLI_PASSWORD_AUTH 1
#define getpass(prompt) ((char *)NULL)

/* Faster ciphers and hashes at the cost of a larger binary. */
#define DROPBEAR_SMALL_CODE 0
