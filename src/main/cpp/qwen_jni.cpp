#include <jni.h>
#include "llama.h"

#include <exception>
#include <memory>
#include <string>
#include <vector>

namespace {

jbyteArray fail(JNIEnv *env, const char *message) {
if (!env->ExceptionCheck()) {
jclass type = env->FindClass("java/io/IOException");
if (type != nullptr) {
env->ThrowNew(type, message);
}
}
return nullptr;
}

} // namespace

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_localassistant_qwentest_MainActivity_runQwen(
JNIEnv *env, jclass, jbyteArray pathBytes, jint threads) {
try {
if (pathBytes == nullptr) {
return fail(env, "Model path is missing.");
}
const jsize length = env->GetArrayLength(pathBytes);
if (length == 0) {
return fail(env, "Model path is empty.");
}

std::string path(length, '\0');
env->GetByteArrayRegion(pathBytes, 0, length,
reinterpret_cast<jbyte *>(path.data()));
if (env->ExceptionCheck()) {
return nullptr;
}

static const bool initialized = [] {
llama_backend_init();
return true;
}();
(void) initialized;

auto modelParams = llama_model_default_params();
modelParams.n_gpu_layers = 0;
modelParams.use_mmap = true;

std::unique_ptr<llama_model, decltype(&llama_model_free)> model(
llama_model_load_from_file(path.c_str(), modelParams), llama_model_free);
if (!model) {
return fail(env, "Could not load the GGUF model.");
}

auto contextParams = llama_context_default_params();
contextParams.n_ctx = 512;
contextParams.n_batch = 128;
contextParams.n_ubatch = 128;
contextParams.n_threads = threads;
contextParams.n_threads_batch = threads;

std::unique_ptr<llama_context, decltype(&llama_free)> context(
llama_init_from_model(model.get(), contextParams), llama_free);
if (!context) {
return fail(env, "Could not create the model context.");
}

const llama_vocab *vocab = llama_model_get_vocab(model.get());
const std::string prompt =
"<|" "im_start" "|>system\n"
"Ты полезный помощник.<|" "im_end" "|>\n"
"<|" "im_start" "|>user\n"
"Сколько будет 2 + 2? Ответь только числом.<|" "im_end" "|>\n"
"<|" "im_start" "|>assistant\n";

std::vector<llama_token> tokens(128);
const int count = llama_tokenize(
vocab, prompt.data(), static_cast<int>(prompt.size()),
tokens.data(), static_cast<int>(tokens.size()), false, true);
if (count <= 0) {
return fail(env, "Could not tokenize the test prompt.");
}
if (llama_decode(context.get(), llama_batch_get_one(tokens.data(), count)) != 0) {
return fail(env, "Could not evaluate the test prompt.");
}

std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
llama_sampler_init_greedy(), llama_sampler_free);
if (!sampler) {
return fail(env, "Could not create the sampler.");
}

std::string answer;
for (int i = 0; i < 24; ++i) {
llama_token token = llama_sampler_sample(sampler.get(), context.get(), -1);
if (llama_vocab_is_eog(vocab, token)) {
break;
}

std::vector<char> piece(128);
int size = llama_token_to_piece(
vocab, token, piece.data(), static_cast<int>(piece.size()), 0, false);
if (size < 0) {
piece.resize(static_cast<std::size_t>(-size));
size = llama_token_to_piece(
vocab, token, piece.data(), static_cast<int>(piece.size()), 0, false);
}
if (size < 0) {
return fail(env, "Could not decode an output token.");
}
answer.append(piece.data(), static_cast<std::size_t>(size));

if (i + 1 < 24 &&
llama_decode(context.get(), llama_batch_get_one(&token, 1)) != 0) {
return fail(env, "Could not generate the next token.");
}
}

const auto size = static_cast<jsize>(answer.size());
jbyteArray result = env->NewByteArray(size);
if (result != nullptr && size > 0) {
env->SetByteArrayRegion(
result, 0, size, reinterpret_cast<const jbyte *>(answer.data()));
}
return result;
} catch (const std::exception &) {
return fail(env, "Native inference failed; see Android logcat for llama.cpp messages.");
} catch (...) {
return fail(env, "Unknown native inference error.");
}
}
