#include <jni.h>
#include "llama.h"

#include <algorithm>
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

std::string readBytes(JNIEnv *env, jbyteArray bytes) {
const jsize size = env->GetArrayLength(bytes);
std::string text(size, '\0');
if (size > 0) {
env->GetByteArrayRegion(
bytes, 0, size, reinterpret_cast<jbyte *>(text.data()));
}
return text;
}

} // namespace

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_localassistant_qwentest_MainActivity_runQwenQuestion(
JNIEnv *env, jclass, jbyteArray pathBytes,
jbyteArray questionBytes, jint threads, jboolean codeMode) {
try {
if (pathBytes == nullptr || questionBytes == nullptr) {
return fail(env, "Не указан файл модели или вопрос.");
}
if (env->GetArrayLength(questionBytes) > 4096) {
return fail(env, "Вопрос слишком длинный. Сократи его.");
}

const std::string path = readBytes(env, pathBytes);
if (env->ExceptionCheck()) {
return nullptr;
}
const std::string question = readBytes(env, questionBytes);
if (env->ExceptionCheck()) {
return nullptr;
}
if (path.empty() || question.empty()) {
return fail(env, "Выбери модель и введи вопрос.");
}

static const bool backendReady = [] {
llama_backend_init();
return true;
}();
(void) backendReady;

auto modelParams = llama_model_default_params();
modelParams.n_gpu_layers = 0;
modelParams.use_mmap = true;

std::unique_ptr<llama_model, decltype(&llama_model_free)> model(
llama_model_load_from_file(path.c_str(), modelParams),
llama_model_free);
if (!model) {
return fail(env, "Не удалось загрузить GGUF.");
}

const llama_vocab *vocab = llama_model_get_vocab(model.get());
if (vocab == nullptr) {
return fail(env, "Не удалось прочитать словарь модели.");
}

const bool workshop = codeMode == JNI_TRUE;
const int contextSize = workshop ? 2048 : 1024;
const int maxAnswerTokens = workshop ? 768 : 192;
const int maxPromptTokens = contextSize - maxAnswerTokens;

const std::string start = "<|" "im_start" "|>";
const std::string end = "<|" "im_end" "|>";
const std::string prefix =
start + "system\nОтвечай на языке вопроса, ясно и по делу."
+ end + "\n" + start + "user\n";
const std::string suffix = end + "\n" + start + "assistant\n";

std::vector<llama_token> tokens;
auto appendTokens = [&](const std::string &text, bool parseSpecial) {
std::vector<llama_token> buffer(maxPromptTokens);
const int count = llama_tokenize(
vocab, text.data(), static_cast<int>(text.size()),
buffer.data(), static_cast<int>(buffer.size()),
false, parseSpecial);
if (count < 0 || tokens.size() + static_cast<std::size_t>(count)
> static_cast<std::size_t>(maxPromptTokens)) {
return false;
}
tokens.insert(tokens.end(), buffer.begin(), buffer.begin() + count);
return true;
};

if (!appendTokens(prefix, true) ||
!appendTokens(question, false) ||
!appendTokens(suffix, true)) {
return fail(env, "Вопрос не помещается в контекст. Сократи его.");
}

auto contextParams = llama_context_default_params();
contextParams.n_ctx = contextSize;
contextParams.n_batch = maxPromptTokens;
contextParams.n_ubatch = 128;
contextParams.n_threads = std::max(1, std::min(4, static_cast<int>(threads)));
contextParams.n_threads_batch = contextParams.n_threads;

std::unique_ptr<llama_context, decltype(&llama_free)> context(
llama_init_from_model(model.get(), contextParams), llama_free);
if (!context) {
return fail(env, "Не удалось создать контекст модели.");
}

if (llama_decode(context.get(), llama_batch_get_one(
tokens.data(), static_cast<int>(tokens.size()))) != 0) {
return fail(env, "Не удалось обработать вопрос.");
}

std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
llama_sampler_init_greedy(), llama_sampler_free);
if (!sampler) {
return fail(env, "Не удалось запустить генерацию ответа.");
}

std::string answer;
std::vector<char> piece(128);
for (int i = 0; i < maxAnswerTokens; ++i) {
llama_token token = llama_sampler_sample(sampler.get(), context.get(), -1);
if (llama_vocab_is_eog(vocab, token)) {
break;
}

int size = llama_token_to_piece(
vocab, token, piece.data(), static_cast<int>(piece.size()), 0, false);
if (size < 0) {
piece.resize(static_cast<std::size_t>(-size));
size = llama_token_to_piece(
vocab, token, piece.data(), static_cast<int>(piece.size()), 0, false);
}
if (size < 0) {
return fail(env, "Не удалось прочитать часть ответа.");
}
answer.append(piece.data(), static_cast<std::size_t>(size));

if (i + 1 < maxAnswerTokens &&
llama_decode(context.get(), llama_batch_get_one(&token, 1)) != 0) {
return fail(env, "Генерация ответа прервалась.");
}
}

const auto size = static_cast<jsize>(answer.size());
jbyteArray result = env->NewByteArray(size);
if (result != nullptr && size > 0) {
env->SetByteArrayRegion(
result, 0, size, reinterpret_cast<const jbyte *>(answer.data()));
}
return result;
} catch (...) {
return fail(env, "Ошибка при запуске Qwen.");
}
}
