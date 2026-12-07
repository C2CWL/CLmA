#include <jni.h>
#include "chat_sqlite_api.h"
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>

#define DIRECT_INSTALL "clma_install_chat_tokenizer"
static char *bundled_tokenizer;
static int (*auto_ext)(void (*)(void));
static int (*create_fn)(sqlite3 *, const char *, int, int, void *,
                       void (*)(sqlite3_context *, int, sqlite3_value **),
                       void (*)(sqlite3_context *, int, sqlite3_value **),
                       void (*)(sqlite3_context *), void (*)(void *));
static void *(*user_state)(sqlite3_context *);
static sqlite3 *(*context_db)(sqlite3_context *);
static int (*db_conf)(sqlite3 *, int, ...);
static int (*load_ext)(sqlite3 *, const char *, const char *, char **);
static void (*free_err)(void *);
static void (*ret_int)(sqlite3_context *, int);
static void (*ret_error)(sqlite3_context *, const char *, int);

static void init_tokenizer(sqlite3_context *ctx, int argc, sqlite3_value **args) {
    (void) argc;
    (void) args;
    int *state = user_state(ctx);
    if (*state == 1) {
        ret_int(ctx, 1);
        return;
    }
    if (*state < 0) {
        ret_error(ctx, "Chat tokenizer initialization failed", -1);
        return;
    }
    *state = -1;
    sqlite3 *db = context_db(ctx);
    int enabled = 0;
    int rc = db_conf(db, SQLITE_DBCONFIG_ENABLE_LOAD_EXTENSION, 1, &enabled);
    char *detail = NULL;
    if (rc == SQLITE_OK && enabled == 1) {
        rc = load_ext(db, bundled_tokenizer, "sqlite3_simple_init", &detail);
    } else if (rc == SQLITE_OK) {
        rc = SQLITE_ERROR;
    }
    if (detail) free_err(detail);
    const int disable_rc = db_conf(db, SQLITE_DBCONFIG_ENABLE_LOAD_EXTENSION, 0, &enabled);
    if (rc != SQLITE_OK || disable_rc != SQLITE_OK || enabled != 0) {
        ret_error(ctx, "Chat tokenizer initialization failed", -1);
        return;
    }
    *state = 1;
    ret_int(ctx, 1);
}

static int register_connection(sqlite3 *db, char **err, const sqlite3_api_routines *api) {
    (void) err;
    (void) api;
    int *state = calloc(1, sizeof *state);
    if (!state) return SQLITE_NOMEM;
    /* No schema reads or tokenizer calls in the auto-extension hook before the key. */
    return create_fn(db, DIRECT_INSTALL, 0, SQLITE_UTF8 | SQLITE_DIRECTONLY, state,
                     init_tokenizer, NULL, NULL, free);
}

JNIEXPORT jboolean JNICALL
Java_com_clma_app_data_db_EncryptedChatTokenizer_nativeInstall(JNIEnv *env, jobject self,
                                                               jstring installed_path) {
    (void) self;
    /* Caller must serialize installation with all SQLCipher opening operations. */
    if (bundled_tokenizer) return JNI_TRUE;
    if (!installed_path) return JNI_FALSE;
    const char *file = (*env)->GetStringUTFChars(env, installed_path, NULL);
    if (!file) return JNI_FALSE;
    const char *basename = strrchr(file, '/');
    char *path = file[0] == '/' && basename && strcmp(basename, "/libsimple.so") == 0
                   ? strdup(file) : NULL;
    (*env)->ReleaseStringUTFChars(env, installed_path, file);
    if (!path) return JNI_FALSE;
    void *codec = dlopen("libsqlcipher.so", RTLD_NOW | RTLD_LOCAL);
    if (!codec) { free(path); return JNI_FALSE; }
#define LOOKUP(member, name) do { \
    *(void **)(&member) = dlsym(codec, name); \
    if (!member) goto fail; \
} while (0)
    LOOKUP(auto_ext, "sqlite3_auto_extension");
    LOOKUP(create_fn, "sqlite3_create_function_v2");
    LOOKUP(user_state, "sqlite3_user_data");
    LOOKUP(context_db, "sqlite3_context_db_handle");
    LOOKUP(db_conf, "sqlite3_db_config");
    LOOKUP(load_ext, "sqlite3_load_extension");
    LOOKUP(free_err, "sqlite3_free");
    LOOKUP(ret_int, "sqlite3_result_int");
    LOOKUP(ret_error, "sqlite3_result_error");
#undef LOOKUP
    bundled_tokenizer = path;
    if (auto_ext((void (*)(void)) register_connection) == SQLITE_OK) return JNI_TRUE;
    bundled_tokenizer = NULL;
fail:
    dlclose(codec);
    free(path);
    return JNI_FALSE;
}

