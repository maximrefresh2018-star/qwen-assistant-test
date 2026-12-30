#include <jni.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <vector>
#include <algorithm>
#include <android/log.h>
#include "llama.h"

namespace {
std::atomic<bool> cancelled{false};
std::mutex inference;
std::once_flag initialized;
std::string bytes(JNIEnv * env,jbyteArray a) {
    if (!a) return {};
    std::string s(env->GetArrayLength(a),'\0');
    if (!s.empty()) env->GetByteArrayRegion(a,0,s.size(),reinterpret_cast<jbyte*>(s.data()));
    return s;
}
void fail(JNIEnv *env,const char* msg) {
    jclass cls=env->FindClass("java/io/IOException");
    if (cls) env->ThrowNew(cls,msg);
}
bool should_abort(void*) { return cancelled.load(); }
void llamaLog(enum ggml_log_level level,const char * msg,void*) {
    if(level>=GGML_LOG_LEVEL_INFO && msg) __android_log_write(ANDROID_LOG_INFO,"HenryLlama",msg);
}
void stage(const char * name) { __android_log_print(ANDROID_LOG_INFO,"HenryAI","HENRY_LLM_STAGE %s",name); }
}
extern "C" JNIEXPORT void JNICALL Java_com_henry_assistant_LocalAi_nativeCancel(JNIEnv*,jclass) {cancelled.store(true);}
extern "C" JNIEXPORT void JNICALL Java_com_henry_assistant_LocalAi_nativeResetCancel(JNIEnv*,jclass) {cancelled.store(false);}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_henry_assistant_LocalAi_nativeGenerate(JNIEnv* env,jclass,jbyteArray file,jbyteArray text,jint threads,jint limit) {
    std::lock_guard<std::mutex> lock(inference);
    if(cancelled.load()){fail(env,"Cancelled");return nullptr;}
    stage("enter");
    std::call_once(initialized,[]{llama_log_set(llamaLog,nullptr);llama_backend_init();});
    stage("backend_ready");
    std::string path=bytes(env,file),prompt=bytes(env,text);
    llama_model_params mp=llama_model_default_params();mp.n_gpu_layers=0;mp.use_mmap=true;
    std::unique_ptr<llama_model,decltype(&llama_model_free)> model(llama_model_load_from_file(path.c_str(),mp),llama_model_free);
    if(!model){fail(env,"Cannot load GGUF model");return nullptr;}
    stage("model_loaded");
    const llama_vocab* vocab=llama_model_get_vocab(model.get());
    int n=-llama_tokenize(vocab,prompt.data(),prompt.size(),nullptr,0,false,true);
    if(n<=0||n>1750){fail(env,"Prompt too long");return nullptr;}
    std::vector<llama_token> tokens(n);
    if(llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),n,false,true)!=n){fail(env,"Tokenizer failed");return nullptr;}
    if(cancelled.load()){fail(env,"Cancelled");return nullptr;}
    llama_context_params cp=llama_context_default_params();cp.n_ctx=2048;cp.n_batch=256;cp.n_ubatch=128;
    cp.n_threads=std::clamp<int>(threads,1,6);cp.n_threads_batch=cp.n_threads;cp.no_perf=true;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model.get(),cp),llama_free);
    if(!ctx){fail(env,"Cannot allocate model context");return nullptr;}
    stage("context_ready");
    llama_set_abort_callback(ctx.get(),should_abort,nullptr);
    for(size_t offset=0;offset<tokens.size();offset+=256){
        int count=std::min<size_t>(256,tokens.size()-offset);
        if(cancelled.load()||llama_decode(ctx.get(),llama_batch_get_one(tokens.data()+offset,count))){fail(env,"Prompt evaluation failed or cancelled");return nullptr;}
    }
    stage("prefill_ready");
    auto sp=llama_sampler_chain_default_params();sp.no_perf=true;
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sp),llama_sampler_free);
    if(!sampler){fail(env,"Sampler allocation failed");return nullptr;}
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_greedy());
    std::string output;
    int generated=0;limit=std::clamp<int>(limit,1,192);
    for(int i=0;i<limit&&!cancelled.load();++i){
        llama_token id=llama_sampler_sample(sampler.get(),ctx.get(),-1);
        if(llama_vocab_is_eog(vocab,id))break;
        char tmp[256];int k=llama_token_to_piece(vocab,id,tmp,sizeof(tmp),0,false);
        if(k<0){std::vector<char> big(-k);int v=llama_token_to_piece(vocab,id,big.data(),big.size(),0,false);if(v>0)output.append(big.data(),v);}
        else if(k>0)output.append(tmp,k);
        ++generated;
        if(generated==1)stage("first_token");
        if(i+1<limit&&llama_decode(ctx.get(),llama_batch_get_one(&id,1))){fail(env,"Generation failed or cancelled");return nullptr;}
    }
    if(cancelled.load()||output.empty()){fail(env,"No model answer or cancelled");return nullptr;}
    __android_log_print(ANDROID_LOG_INFO,"HenryAI","HENRY_LLM_GENERATED tokens=%d prompt_tokens=%d",generated,n);
    auto out=env->NewByteArray(output.size());if(out)env->SetByteArrayRegion(out,0,output.size(),reinterpret_cast<const jbyte*>(output.data()));
    return out;
}
