/* Packer of the extensions: pack.c e|d < data > result; sign.py compiles and runs it, the app unpacks with extension/ContextPack.kt – the same model, so change both.
   Each bit is predicted from the previous 1–8 bytes, the word and the longest earlier match, and an arithmetic coder writes only what was not expected.
   Only whole numbers: the result must be the same on every machine. Build with -fwrapv.
   "CIDC", u8 1, u8 number of blocks, per block u32 size, u32 packed size; u32 CRC-32 of the data; blocks. Big-endian. */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef uint8_t u8; typedef uint32_t u32; typedef int32_t i32; typedef int64_t i64;
enum { N = 7, IN = N + 3, ROW = 16, BLOCK = 2 << 20, MAX = 16 << 20, MIN_MATCH = 4, MAX_MATCH = 400, LIMIT = 20 };
#define C1 0x9E3779B1u
#define C2 0x85EBCA6Bu
#define C3 0x2F0B4C47u

static i32 squash_[4096], stretch_[4096];
static i32 squash(i32 d) { return squash_[(d < -2047 ? -2047 : d > 2047 ? 2047 : d) + 2048]; }

static void tables(void) {
    static const i32 t[33] = {1, 2, 3, 6, 10, 16, 27, 45, 73, 120, 194, 310, 488, 747, 1101, 1546, 2047, 2549, 2994, 3348, 3607, 3785, 3901, 3975, 4022, 4050, 4068, 4079, 4085, 4089, 4092, 4093, 4094};
    for (i32 d = -2047, p = 0; d <= 2047; d++) {
        i32 i = (d >> 7) + 16, w = d & 127, v = (t[i] * (128 - w) + t[i + 1] * w + 64) >> 7;
        squash_[d + 2048] = v;
        while (p <= v) stretch_[p++] = d;
        if (d == 2047) while (p < 4096) stretch_[p++] = d;
    }
    squash_[0] = 1;
}

/* Packs (decode = 0) or unpacks a block of n bytes of `raw`; `io` has the packed bytes. Returns the number of packed bytes. */
static u32 run(u8 *raw, u32 n, u8 *io, u32 size, int decode) {
    int bits = 14; while (bits < 20 && (1u << (bits - 1)) < n) bits++;
    u32 cells = 1u << bits, x1 = 0, x2 = ~0u, x = 0, at = 0, word = 0, previous = 0, match = 0, length = 0, h[N], *row[N];
    u32 *table = malloc((size_t)N * 4 << bits), *last = calloc(1 << 18, 4);
    i32 *w0 = malloc(4 * 256 * ROW), *w1 = malloc(4 * 256 * ROW), *w2 = malloc(4 * 256 * ROW), *a1 = malloc(4 * 256 * 33), *a2 = malloc(4 * 65536 * 33), trust[32], in[ROW] = {0};
    u8 *b = calloc(1, n + 9); b += 8;
    for (u32 i = 0; i < N * cells; i++) table[i] = i & 15 ? 1u << 31 : 0;   /* 16 cells: the check of the context, then probability << 10 | count */
    for (int i = 0; i < 256 * ROW; i++) w0[i] = w1[i] = w2[i] = 19660;
    for (int i = 0; i < 65536 * 33; i++) { a2[i] = squash((i % 33 - 16) * 128) * 16; if (i < 256 * 33) a1[i] = a2[i]; }
    for (int i = 0; i < 32; i++) trust[i] = 49152;
    if (decode) for (int i = 0; i < 4; i++) x = x << 8 | (at < size ? io[at] : 0), at++;
    for (u32 pos = 0; pos < n; pos++) {
        u8 *p = b + pos;
        u32 c1 = p[-1], c4 = c1 | p[-2] << 8 | p[-3] << 16 | (u32)p[-4] << 24, c8 = p[-5] | p[-6] << 8;
        int letter = (c1 | 32) - 'a' < 26u || c1 - '0' < 10u || c1 == '_' || c1 == '$' || c1 > 127;
        if (letter) word = (word + c1 + 1) * C3; else if (word) { previous = word; word = 0; }
        u32 c[N] = {c1, c4 & 0xffff, c4 & 0xffffff, c4, c4 * C1 ^ c8 * C2, word ^ (letter ? 0 : c1 * 0x3D4D51CBu) ^ previous * 0x2C1B3C6Du, (c4 & 0xffff) | (word << 16 ^ (word & 0xffff0000u))};
        for (u32 i = 0; i < N; i++) { h[i] = (c[i] + i * 0x1F123BB5u + 1) * C1; h[i] ^= h[i] >> 15; h[i] *= C2; }
        if (length && b[match] == c1) { length++; match++; } else length = 0;
        if (pos >= MIN_MATCH) {
            u32 k = 0;
            for (int i = 1; i <= MIN_MATCH; i++) k = (k + p[-i] + 1) * C3;
            k = (k ^ k >> 15) >> 14;
            if (!length && (match = last[k])) { while (length < MAX_MATCH && match > length && b[match - 1 - length] == p[-1 - (i32)length]) length++; if (length < MIN_MATCH) length = 0; }
            last[k] = pos;
        }
        u32 near = !length ? 0 : length < 16 ? length : length < 32 ? 16 + ((length - 16) >> 2) : length < MAX_MATCH ? 20 + ((length - 32) >> 5) : 31, expected = length ? b[match] | 256 : 0;
        u32 c0 = 1;
        for (int bit = 7; bit >= 0; bit--) {
            if (bit == 7 || bit == 3) for (int i = 0; i < N; i++) {
                u32 g = h[i] + (bit == 3 ? c0 * C1 : 0);
                g ^= g >> 16; g *= 0x2545F491u;
                u32 *r = row[i] = table + ((size_t)i << bits) + (g >> (36 - bits) << 4), check = (g & 0xfff) + 1;
                if (r[0] != check) { r[0] = check; for (int j = 1; j < 16; j++) r[j] = 1u << 31; }
            }
            u32 node = bit > 3 ? c0 : (c0 & ((1 << (3 - bit)) - 1)) | 1 << (3 - bit), guess = 0, state = 0;
            for (int i = 0; i < N; i++) { u32 v = row[i][node]; in[i] = v & 1023 ? stretch_[v >> 20] : 0; }
            in[N] = in[N + 1] = 0; in[N + 2] = 256;
            if (expected && expected >> (bit + 1) == c0) {
                state = near; guess = expected >> bit & 1;
                i32 s = stretch_[trust[state] >> 4], r = (trust[state] - 32768) >> 5;
                in[N] = guess ? s : -s; in[N + 1] = guess ? r : -r;
            }
            i32 *v0 = w0 + (state * 8 + bit) * ROW, *v1 = w1 + c0 * ROW, *v2 = w2 + c1 * ROW;
            i64 d0 = 0, d1 = 0, d2 = 0;
            for (int i = 0; i < IN; i++) { d0 += (i64)in[i] * v0[i]; d1 += (i64)in[i] * v1[i]; d2 += (i64)in[i] * v2[i]; }
            #define CLAMP(d) (i32)((d >> 16) > 2047 ? 2047 : (d >> 16) < -2047 ? -2047 : d >> 16)
            i32 e0 = CLAMP(d0), e1 = CLAMP(d1), e2 = CLAMP(d2), e = (e0 + e1 + e2) / 3, j = (e + 2048) >> 7, w = (e + 2048) & 127;
            i32 *a = a1 + c0 * 33 + j, *z = a2 + (c0 | c1 << 8) * 33 + j;
            i32 q = (2 * squash(e) + ((a[0] * (128 - w) + a[1] * w) >> 11) + ((z[0] * (128 - w) + z[1] * w) >> 11) + 2) >> 2;
            q = q < 1 ? 1 : q > 4095 ? 4095 : q;
            u32 middle = x1 + (x2 - x1 >> 12) * q;
            int y = decode ? x <= middle : raw[pos] >> bit & 1;
            if (y) x2 = middle; else x1 = middle + 1;
            while (!((x1 ^ x2) >> 24)) { if (decode) x = x << 8 | (at < size ? io[at] : 0); else io[at] = x2 >> 24; at++; x1 <<= 8; x2 = x2 << 8 | 255; }
            i32 r0 = ((y << 12) - squash(e0)) * 18, r1 = ((y << 12) - squash(e1)) * 18, r2 = ((y << 12) - squash(e2)) * 18;
            for (int i = 0; i < IN; i++) { v0[i] += (in[i] * r0 + 8192) >> 14; v1[i] += (in[i] * r1 + 8192) >> 14; v2[i] += (in[i] * r2 + 8192) >> 14; }
            for (int i = 0; i < N; i++) {
                u32 v = row[i][node], k = v & 1023; i32 pr = v >> 10;
                pr += (i32)((i64)(((y ? 4194303 : 0) - pr) >> 3) * (131072 / (2 * k + 3)) >> 13);
                row[i][node] = (u32)pr << 10 | (k < LIMIT ? k + 1 : k);
            }
            if (state) trust[state] += ((y == (int)guess ? 65535 : 0) - trust[state]) >> 6;
            i32 g = y << 16;
            a[0] += (g - a[0]) >> 6; a[1] += (g - a[1]) >> 6; z[0] += (g - z[0]) >> 6; z[1] += (g - z[1]) >> 6;
            c0 = c0 << 1 | y;
        }
        *p = c0;
    }
    if (decode) memcpy(raw, b, n); else for (int i = 0; i < 4; i++) io[at++] = x1 >> 24, x1 <<= 8;
    free(table); free(last); free(w0); free(w1); free(w2); free(a1); free(a2); free(b - 8);
    return at;
}

static u32 crc(const u8 *p, u32 n) { u32 c = ~0u; while (n--) { c ^= *p++; for (int i = 0; i < 8; i++) c = c >> 1 ^ (c & 1 ? 0xEDB88320u : 0); } return ~c; }
static void put(u8 *p, u32 v) { for (int i = 0; i < 4; i++) p[i] = v >> (24 - 8 * i); }
static u32 get(const u8 *p) { return (u32)p[0] << 24 | p[1] << 16 | p[2] << 8 | p[3]; }
static int fail(const char *text) { fprintf(stderr, "pack.c: %s\n", text); return 1; }

int main(int count, char **args) {
    u8 *in = malloc(MAX + 1), *out = malloc(MAX + MAX / 8 + 4096);
    u32 n = fread(in, 1, MAX + 1, stdin), size = 0;
    if (count != 2 || (*args[1] != 'e' && *args[1] != 'd')) return fail("e|d");
    if (n > MAX) return fail("too large");
    tables();
    if (*args[1] == 'e') {
        u32 blocks = n ? (n + BLOCK - 1) / BLOCK : 0;
        memcpy(out, "CIDC\1", 5); out[5] = blocks; size = 10 + 8 * blocks; put(out + size - 4, crc(in, n));
        for (u32 i = 0; i < blocks; i++) {
            u32 from = (u32)((uint64_t)n * i / blocks), to = (u32)((uint64_t)n * (i + 1) / blocks), k = run(in + from, to - from, out + size, 0, 0);
            put(out + 6 + 8 * i, to - from); put(out + 10 + 8 * i, k); size += k;
        }
    } else {
        if (n < 10 || memcmp(in, "CIDC\1", 5)) return fail("not a pack");
        u32 blocks = in[5], at = 10 + 8 * blocks;
        if (at > n) return fail("too short");
        for (u32 i = 0; i < blocks; i++) {
            u32 r = get(in + 6 + 8 * i), k = get(in + 10 + 8 * i);
            if (r > BLOCK || r > MAX - size || k > n - at) return fail("wrong block");
            run(out + size, r, in + at, k, 1); size += r; at += k;
        }
        if (at != n || crc(out, size) != get(in + 6 + 8 * blocks)) return fail("damaged");
    }
    return fwrite(out, 1, size, stdout) == size ? 0 : fail("write");
}
