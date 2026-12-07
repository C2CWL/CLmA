#ifndef CLMA_CHAT_SQLITE_API_H
#define CLMA_CHAT_SQLITE_API_H
/* Public ABI subset used by dlsym. The fixture compiles this code against the
 * official SQLCipher v4.21.0 sqlite3.h as well. No private connection pointers. */
#ifdef CLMA_USE_OFFICIAL_SQLITE_HEADER
#include <sqlite3.h>
#else
typedef struct sqlite3 sqlite3;
typedef struct sqlite3_context sqlite3_context;
typedef struct sqlite3_value sqlite3_value;
typedef struct sqlite3_api_routines sqlite3_api_routines;
#define SQLITE_OK 0
#define SQLITE_ERROR 1
#define SQLITE_NOMEM 7
#define SQLITE_UTF8 1
#define SQLITE_DIRECTONLY 0x000080000
#define SQLITE_OK_LOAD_PERMANENTLY (SQLITE_OK | (1 << 8))
#endif
#endif
