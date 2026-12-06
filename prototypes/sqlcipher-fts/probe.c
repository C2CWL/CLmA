/* Synthetic CLI only: never open an existing app database or any caller-selected path. */
#include <sqlite3.h>
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

typedef int (*row_callback)(void *, int, char **, char **);
static int (*open_db)(const char *, sqlite3 **, int, const char *);
static int (*key_db)(sqlite3 *, const void *, int);
static int (*exec_db)(sqlite3 *, const char *, row_callback, void *, char **);
static int (*config_db)(sqlite3 *, int, ...);
static int (*load_extension)(sqlite3 *, const char *, const char *, char **);
static int (*close_db)(sqlite3 *);
static const char *(*errmsg)(sqlite3 *);
static void (*free_db)(void *);

static void fail(const char *reason) {
    fprintf(stderr, "FAIL: %s\n", reason);
    exit(1);
}

static void check(int rc, sqlite3 *db, const char *operation) {
    if (rc != SQLITE_OK) {
        fprintf(stderr, "%s: %s (rc=%d)\n", operation, db ? errmsg(db) : "unknown", rc);
        exit(1);
    }
}

static void *symbol(void *library, const char *name) {
    void *value = dlsym(library, name);
    if (!value) fail(name);
    return value;
}

static void exec(sqlite3 *db, const char *sql) {
    check(exec_db(db, sql, NULL, NULL, NULL), db, sql);
}

typedef struct Result {
    int count;
    char text[1024];
} Result;

static int capture(void *shared, int cols, char **values, char **names) {
    Result *result = shared;
    (void) names;
    if (cols != 1 || !values[0] || result->count++ ||
        strlen(values[0]) >= sizeof result->text) return 1;
    strcpy(result->text, values[0]);
    return 0;
}

static Result scalar(sqlite3 *db, const char *sql) {
    Result result = {0};
    check(exec_db(db, sql, capture, &result, NULL), db, sql);
    return result;
}

static void assert_equal(Result result, const char *expected) {
    if (result.count != 1 || strcmp(result.text, expected) != 0) fail("scalar did not match fixture");
}

static void reject(sqlite3 *db, const char *sql, const char *operation) {
    int rc = exec_db(db, sql, NULL, NULL, NULL);
    if (rc != SQLITE_NOTADB && rc != SQLITE_CORRUPT && rc != SQLITE_AUTH) {
        fprintf(stderr, "%s: expected unreadable DB, rc=%d\n", operation, rc);
        exit(1);
    }
}

static sqlite3 *open_fixture(const char *filename, const char *secret, int wanted_flags) {
    sqlite3 *db = NULL;
    check(open_db(filename, &db, wanted_flags, NULL), db, "open fixture");
    if (secret) check(key_db(db, secret, (int)strlen(secret)), db, "supply fixture key");
    return db;
}

/* Only the C function is enabled, only for this hard-coded bundle path. */
static void attach_bundle_tokenizer(sqlite3 *db) {
    int enabled = 0;
    check(config_db(db, SQLITE_DBCONFIG_ENABLE_LOAD_EXTENSION, 1, &enabled), db, "temporarily enable C loader");
    if (!enabled) fail("C extension loading is disabled in this build");
    char *error = NULL;
    int sql_rc = exec_db(db, "SELECT load_extension('./libsimple.so','sqlite3_simple_init')",
                         NULL, NULL, &error);
    if (sql_rc == SQLITE_OK || !error || !strstr(error, "not authorized"))
        fail("SQL extension loader was not explicitly denied while C loader was enabled");
    free_db(error);
    error = NULL;
    int rc = load_extension(db, "./libsimple.so", "sqlite3_simple_init", &error);
    check(config_db(db, SQLITE_DBCONFIG_ENABLE_LOAD_EXTENSION, 0, &enabled), db, "disable C loader");
    if (enabled) fail("C extension loading remained enabled");
    if (rc != SQLITE_OK) {
        fprintf(stderr, "bundled tokenizer: %s\n", error ? error : errmsg(db));
        free_db(error);
        fail("extension could not register");
    }
    error = NULL;
    int c_rc = load_extension(db, "./libsimple.so", "sqlite3_simple_init", &error);
    if (c_rc == SQLITE_OK || !error || !strstr(error, "not authorized"))
        fail("C extension loader was not explicitly denied after registration");
    free_db(error);
    Result dictionary = scalar(db, "SELECT jieba_dict('dict')");
    if (dictionary.count != 1) fail("dictionary configuration returned no value");
}

static const char *chinese_fixture = "北京大学参观安排";

static void write_fixture(sqlite3 *db) {
    exec(db, "PRAGMA journal_mode = WAL");
    exec(db, "PRAGMA user_version = 39");
    exec(db, "CREATE TABLE message_node (id TEXT PRIMARY KEY, messages TEXT NOT NULL, select_index INTEGER NOT NULL)");
    exec(db, "CREATE VIRTUAL TABLE message_fts USING fts5(text,node_id UNINDEXED,tokenize='simple')");
    exec(db, "BEGIN");
    exec(db, "INSERT INTO message_node VALUES ('synthetic-node','[{\"text\":\"北京大学参观安排\",\"toolCallId\":\"fixture\"}]',1)");
    exec(db, "INSERT INTO message_fts VALUES ('北京大学参观安排','synthetic-node')");
    exec(db, "COMMIT");
    assert_equal(scalar(db, "SELECT json_extract(messages,'$[0].toolCallId') FROM message_node"), "fixture");
    assert_equal(scalar(db, "SELECT select_index FROM message_node"), "1");
    assert_equal(scalar(db, "SELECT node_id FROM message_fts WHERE text MATCH jieba_query('北京大学')"),
                 "synthetic-node");
}

static Result snippet(sqlite3 *db) {
    return scalar(db,
        "SELECT simple_snippet(message_fts,0,'[',']','...',30) "
        "FROM message_fts WHERE text MATCH jieba_query('北京大学')");
}

static void no_plain_file(const char *path) {
    FILE *file = fopen(path, "rb");
    if (!file) fail("expected fixture file was not created");
    char hdr[16];
    if (fread(hdr, 1, sizeof hdr, file) != sizeof hdr ||
        memcmp(hdr, "SQLite format 3\0", sizeof hdr) == 0) fail("unencrypted database header");
    rewind(file);
    const unsigned char *test = (const unsigned char *)chinese_fixture;
    size_t n = 0;
    for (int byte; (byte = fgetc(file)) != EOF;) {
        if (byte == test[n]) {
            if (test[++n] == 0) fail("plaintext fixture found in encrypted file");
        } else {
            n = (byte == test[0]);
        }
    }
    fclose(file);
}

int main(void) {
    struct stat st;
    if (stat("encrypted.db", &st) == 0 || stat("baseline.db", &st) == 0 ||
        stat("migrated.db", &st) == 0 || stat("portable.db", &st) == 0)
        fail("run only in an empty fixture directory");
    void *lib = dlopen("./libsqlcipher.so", RTLD_NOW | RTLD_LOCAL);
    if (!lib) fail(dlerror());
    open_db = symbol(lib, "sqlite3_open_v2");
    key_db = symbol(lib, "sqlite3_key");
    exec_db = symbol(lib, "sqlite3_exec");
    config_db = symbol(lib, "sqlite3_db_config");
    load_extension = symbol(lib, "sqlite3_load_extension");
    close_db = symbol(lib, "sqlite3_close");
    errmsg = symbol(lib, "sqlite3_errmsg");
    free_db = symbol(lib, "sqlite3_free");

    sqlite3 *db = open_fixture("baseline.db", NULL, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE);
    attach_bundle_tokenizer(db);
    write_fixture(db);
    Result baseline = snippet(db);
    if (baseline.count != 1 || !strchr(baseline.text, '[')) fail("baseline Chinese snippet not highlighted");
    exec(db, "PRAGMA wal_checkpoint(TRUNCATE)");
    exec(db, "ATTACH DATABASE 'migrated.db' AS enc KEY 'synthetic-proof-password-not-a-real-user-key'");
    exec(db, "SELECT sqlcipher_export('enc')");
    /* Export does not automatically promise Room's PRAGMA metadata. */
    exec(db, "PRAGMA enc.user_version = 39");
    exec(db, "DETACH DATABASE enc");
    check(close_db(db), NULL, "close baseline");
    no_plain_file("migrated.db");

    const char *fixture_key = "synthetic-proof-password-not-a-real-user-key";
    db = open_fixture("encrypted.db", fixture_key, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE);
    Result version = scalar(db, "PRAGMA cipher_version");
    if (version.count != 1 || strncmp(version.text, "4.21.0", 6) != 0) fail("wrong SQLCipher build");
    attach_bundle_tokenizer(db);
    write_fixture(db);
    assert_equal(snippet(db), baseline.text);
    no_plain_file("encrypted.db");
    no_plain_file("encrypted.db-wal");
    check(close_db(db), NULL, "close encrypted db");

    db = open_fixture("encrypted.db", fixture_key, SQLITE_OPEN_READWRITE);
    attach_bundle_tokenizer(db);
    assert_equal(scalar(db, "PRAGMA integrity_check"), "ok");
    if (scalar(db, "PRAGMA cipher_integrity_check").count != 0) fail("cipher MAC check failed");
    assert_equal(snippet(db), baseline.text);
    assert_equal(scalar(db, "SELECT json_extract(messages,'$[0].toolCallId') FROM message_node"), "fixture");
    assert_equal(scalar(db, "PRAGMA user_version"), "39");
    check(close_db(db), NULL, "close reopened encrypted db");
    no_plain_file("encrypted.db");

    db = open_fixture("encrypted.db", "different-synthetic-password", SQLITE_OPEN_READONLY);
    reject(db, "SELECT count(*) FROM sqlite_schema", "wrong key");
    check(close_db(db), NULL, "close wrong-key connection");
    db = open_fixture("encrypted.db", NULL, SQLITE_OPEN_READONLY);
    reject(db, "SELECT count(*) FROM sqlite_schema", "unkeyed connection");
    check(close_db(db), NULL, "close unkeyed connection");
    db = open_fixture("migrated.db", fixture_key, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE);
    attach_bundle_tokenizer(db);
    assert_equal(snippet(db), baseline.text);
    assert_equal(scalar(db, "PRAGMA user_version"), "39");
    exec(db, "ATTACH DATABASE 'portable.db' AS portable KEY ''");
    exec(db, "SELECT sqlcipher_export('portable')");
    exec(db, "PRAGMA portable.user_version = 39");
    exec(db, "DETACH DATABASE portable");
    check(close_db(db), NULL, "close migrated fixture");
    db = open_fixture("portable.db", NULL, SQLITE_OPEN_READONLY);
    attach_bundle_tokenizer(db);
    assert_equal(snippet(db), baseline.text);
    assert_equal(scalar(db, "SELECT json_extract(messages,'$[0].toolCallId') FROM message_node"), "fixture");
    check(close_db(db), NULL, "close portable fixture");

    printf("SQLCipher %s: Chinese FTS/snippet parity, keyed reopen, JSON1, encrypted WAL, wrong/no key rejected, plaintext→encrypted→portable exports verified\n",
           version.text);
    return 0;
}
