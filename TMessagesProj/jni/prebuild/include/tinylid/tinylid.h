/* tinylid: spoken language identification (Rust, C API), linked from the prebuilt libtgrust.a
 * (see prebuild/include/RUST_BUNDLE_COMMITS). The upstream header lives in the tinylid submodule
 * (TMessagesProj/jni/tinylid/include/tinylid.h), which is not initialised in this checkout, so this
 * shim declares exactly the C API surface tinylid_jni.c uses. CMake lists tinylid/include before
 * this directory, so initialising the submodule makes the upstream header win and this file inert.
 * Keep the signatures in sync with tinylid_jni.c; do not add declarations the .a does not export. */
#ifndef TINYLID_H
#define TINYLID_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif

typedef struct TinylidModel TinylidModel;

/* Model weights from memory (copied); NULL when the model is rejected. */
TinylidModel *tinylid_load(const uint8_t *model, size_t len);
void tinylid_free(TinylidModel *model);

/* The model's language codes, in its order; strings valid while the model is loaded. */
uint32_t tinylid_num_languages(const TinylidModel *model);
const char *tinylid_language(const TinylidModel *model, uint32_t i);

/* Mono float PCM at sample_rate Hz -> per-language probabilities into probs (num_languages floats).
 * exact != 0: no padding to the model's window. Returns 0 on success. */
int32_t tinylid_predict(const TinylidModel *model, const float *pcm, size_t n, uint32_t sample_rate,
                        int32_t exact, float *probs);

/* probs limited in place to the comma-separated language codes langs ("ru,en"): a language outside
 * them gives its probability to its closest listed one, else to "other". in and out may alias.
 * Returns 0 on success. */
int32_t tinylid_restrict(const TinylidModel *model, const float *in, const char *langs, float *out);

#ifdef __cplusplus
}
#endif
#endif
