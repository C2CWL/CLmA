#include <jni.h>
#include "chat_sqlite_api.h"
#include <dlfcn.h>
#ifdef __ANDROID__
#include <android/dlext.h>
#endif
#include <stdlib.h>
#include <string.h>

#define DIRECT_INSTALL "clma_install_chat_tokenizer"
static int (*auto_ext)(void (*)(void));
static int (*create_fn)(sqlite3 *, const char *, int, int, void *,
                       void (*)(sqlite3_context *, int, sqlite3_value **),
                       void (*)(sqlite3_context *, int, sqlite3_value **),
                       void (*)(sqlite3_context *), void (*)(void *));
static void *(*user_state)(sqlite3_context *);
static sqlite3 *(*context_db)(sqlite3_context *);
static void (*free_err)(void *);
static void (*ret_int)(sqlite3_context *, int);
static void (*ret_error)(sqlite3_context *, const char *, int);
static int (*simple_init)(sqlite3 *, char **, const sqlite3_api_routines *);
static const sqlite3_api_routines **cipher_api_slot;

typedef struct {
    const sqlite3_api_routines *api;
    int ready;
} TokenizerState;

static void init_tokenizer(sqlite3_context *ctx, int argc, sqlite3_value **args) {
    (void) argc;
    (void) args;
    TokenizerState *state = user_state(ctx);
    if (state->ready == 1) {
        ret_int(ctx, 1);
        return;
    }
    if (state->ready < 0) {
        ret_error(ctx, "Chat tokenizer initialization failed", -1);
        return;
    }
    state->ready = -1;
    char *detail = NULL;
    const int rc = simple_init(context_db(ctx), &detail, state->api);
    if (detail) free_err(detail);
    if ((rc != SQLITE_OK && rc != SQLITE_OK_LOAD_PERMANENTLY) || *cipher_api_slot != state->api) {
        ret_error(ctx, "Chat tokenizer initialization failed", -1);
        return;
    }
    state->ready = 1;
    ret_int(ctx, 1);
}

static int register_connection(sqlite3 *db, char **err, const sqlite3_api_routines *api) {
    (void) err;
    if (!api) return SQLITE_ERROR;
    TokenizerState *state = calloc(1, sizeof *state);
    if (!state) return SQLITE_NOMEM;
    state->api = api;
    /* No schema reads or tokenizer calls before SQLCipher sets the key. */
    return create_fn(db, DIRECT_INSTALL, 0, SQLITE_UTF8 | SQLITE_DIRECTONLY, state,
                     init_tokenizer, NULL, NULL, free);
}

JNIEXPORT jboolean JNICALL
Java_com_clma_app_data_db_EncryptedChatTokenizer_nativeInstall(JNIEnv *env, jobject self,
                                                               jstring installed_path) {
    (void) self;
    /* Kotlin serializes installation before creating any SQLCipher connection. */
    if (simple_init) return JNI_TRUE;
    if (!installed_path) return JNI_FALSE;
    const char *path = (*env)->GetStringUTFChars(env, installed_path, NULL);
    if (!path) return JNI_FALSE;
    const char *basename = strrchr(path, '/');
    void *legacy = NULL, *cipher_extension = NULL, *codec = NULL;
    if (path[0] != '/' || !basename || strcmp(basename, "/libsimple.so") != 0) goto fail;
    legacy = dlopen(path, RTLD_NOW | RTLD_LOCAL);
#ifdef __ANDROID__
    /* Simple stores sqlite3_api in a global. Requery and SQLCipher must never share
       that variable. Load one independent, local instance from the same bundled ELF. */
    const android_dlextinfo options = {.flags = ANDROID_DLEXT_FORCE_LOAD};
    cipher_extension = android_dlopen_ext(path, RTLD_NOW | RTLD_LOCAL, &options);
#else
    /* Linux developer ABI check only; production is restricted to Android. */
    cipher_extension = dlmopen(LM_ID_NEWLM, path, RTLD_NOW | RTLD_LOCAL);
#endif
    if (!legacy || !cipher_extension || legacy == cipher_extension) goto fail;
    void *legacy_slot = dlsym(legacy, "sqlite3_api");
    cipher_api_slot = dlsym(cipher_extension, "sqlite3_api");
    if (!legacy_slot || !cipher_api_slot || legacy_slot == (void *)cipher_api_slot) goto fail;
    *(void **)(&simple_init) = dlsym(cipher_extension, "sqlite3_simple_init");
    if (!simple_init) goto fail;

    codec = dlopen("libsqlcipher.so", RTLD_NOW | RTLD_LOCAL);
    if (!codec) goto fail;
#define LOOKUP(member, name) do { \
    *(void **)(&member) = dlsym(codec, name); \
    if (!member) goto fail; \
} while (0)
    LOOKUP(auto_ext, "sqlite3_auto_extension");
    LOOKUP(create_fn, "sqlite3_create_function_v2");
    LOOKUP(user_state, "sqlite3_user_data");
    LOOKUP(context_db, "sqlite3_context_db_handle");
    LOOKUP(free_err, "sqlite3_free");
    LOOKUP(ret_int, "sqlite3_result_int");
    LOOKUP(ret_error, "sqlite3_result_error");
#undef LOOKUP
    if (auto_ext((void (*)(void)) register_connection) != SQLITE_OK) goto fail;
    (*env)->ReleaseStringUTFChars(env, installed_path, path);
    /* Keep both local handles and the SQLCipher API alive for all pooled connections. */
    return JNI_TRUE;
fail:
    simple_init = NULL;
    cipher_api_slot = NULL;
    if (cipher_extension) dlclose(cipher_extension);
    if (legacy) dlclose(legacy);
    if (codec) dlclose(codec);
    (*env)->ReleaseStringUTFChars(env, installed_path, path);
    return JNI_FALSE;
}
