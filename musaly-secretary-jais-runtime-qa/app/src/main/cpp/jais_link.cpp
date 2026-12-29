#include <jni.h>
#include <llama.h>
#include <chat.h>
#include <common.h>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
#include <algorithm>
#include <cctype>
#include <atomic>
#include <chrono>
#include <mutex>

// Compile-only call-site probe. No model loading, decoding or JNI call to
// these helpers. Future qualified runtime must own verified model and memory.
namespace {
constexpr int MAX_CONTEXT=2048, MAX_FINAL_BYTES=8192;

std::unique_ptr<common_chat_session> setup_jais_session(
        const llama_model * model,
        const std::vector<common_chat_msg> & reviewed_messages) {
    if(!model || reviewed_messages.empty()) throw std::runtime_error("MODEL_REQUIRED");
    char arch[64]={};
    if(llama_model_meta_val_str(model,"general.architecture",arch,sizeof(arch))<=0||
        std::string(arch)!="k2-horizon"||llama_model_has_encoder(model)||
        !llama_model_has_decoder(model))throw std::runtime_error("WRONG_MODEL_ARCH");
    if(!llama_model_chat_template(model,nullptr))throw std::runtime_error("TEMPLATE_REQUIRED");
    auto vocab=llama_model_get_vocab(model);
    if(!vocab)throw std::runtime_error("TOKENIZER_REQUIRED");
    auto templates=common_chat_templates_init(model,"");
    if(!templates)throw std::runtime_error("TEMPLATE_REQUIRED");
    common_chat_templates_inputs input;
    input.messages=reviewed_messages;
    input.add_generation_prompt=true;
    input.use_jinja=true;
    input.tools.clear();
    input.tool_choice=COMMON_CHAT_TOOL_CHOICE_NONE;
    input.parallel_tool_calls=false;
    input.reasoning_format=COMMON_REASONING_FORMAT_AUTO;
    input.chat_template_kwargs["reasoning_effort"]="\"low\"";
    // No arbitrary prompt, grammar, tools or model download is accepted by JNI.
    auto session=std::make_unique<common_chat_session>(templates.get(),vocab,input);
    if(!session->has_template()||session->parser().empty())throw std::runtime_error("PARSER_REQUIRED");
    return session;
}

std::vector<llama_token> tokenize_reviewed_prompt(const llama_vocab * vocab,
                                                 const common_chat_session & session) {
    if(!vocab)throw std::runtime_error("TOKENIZER_REQUIRED");
    std::vector<llama_token> out;
    // Match official server marked-input tokenization path (chat_input_special=false).
    if(llama_vocab_get_add_bos(vocab))out.push_back(llama_vocab_bos(vocab));
    for(const auto &part:session.prompt().parts){
        if(part.is_media())throw std::runtime_error("MEDIA_UNSUPPORTED");
        auto tokens=common_tokenize(vocab,part.text,false,!part.is_input());
        if(out.size()+tokens.size()>MAX_CONTEXT)throw std::runtime_error("CONTEXT_LIMIT");
        out.insert(out.end(),tokens.begin(),tokens.end());
    }
    if(llama_vocab_get_add_eos(vocab))out.push_back(llama_vocab_eos(vocab));
    if(out.empty()||out.size()>MAX_CONTEXT)throw std::runtime_error("CONTEXT_LIMIT");
    return out;
}

// Syntax/link only. A future caller MUST prove EOG/completion before calling.
// No partial/reasoning/tool content ever published as final.
std::string checked_final(common_chat_session &session,const common_chat_input &generated,bool eog){
    if(!eog||generated.empty()||generated.size()>MAX_FINAL_BYTES)throw std::runtime_error("INCOMPLETE");
    const auto & msg=session.finish(generated);
    if(!msg.reasoning_content.empty()||!msg.tool_calls.empty()||!msg.content_parts.empty()||
       msg.content.empty()||msg.content.size()>MAX_FINAL_BYTES)throw std::runtime_error("NON_FINAL");
    std::string lower=msg.content;
    std::transform(lower.begin(),lower.end(),lower.begin(),[](unsigned char c){return static_cast<char>(std::tolower(c));});
    for(const char * marker:{"<ifm|","</ifm|","<|","<think","</think","<analysis","</analysis","<tool"})
        if(lower.find(marker)!=std::string::npos)throw std::runtime_error("NON_FINAL");
    return msg.content;
}

// Isolated synthetic test only. No path API in production; Android test
// verifies exact private file before JNI and rejects unsupported device.
std::mutex qa_mutex;
std::once_flag backend_once;
std::atomic<bool> cancelled{false};
std::atomic<bool> used{false};
using Clock=std::chrono::steady_clock;
struct Stop {
    Clock::time_point deadline;
    bool stopped() const { return cancelled.load()||Clock::now()>=deadline; }
    void check() const { if(stopped())throw std::runtime_error("STOPPED"); }
};
bool abort_qa(void *u){return static_cast<Stop*>(u)->stopped();}
bool progress_qa(float,void *u){return !abort_qa(u);}
void quiet_log(enum ggml_log_level,const char*,void*){}
std::string run_turn(llama_model * model,const std::vector<common_chat_msg>& messages,Stop & stop){
    constexpr int OUT=384, BATCH=64;
    auto session=setup_jais_session(model,messages);
    auto vocab=llama_model_get_vocab(model);
    auto prompt=tokenize_reviewed_prompt(vocab,*session);
    if(prompt.size()+OUT>MAX_CONTEXT)throw std::runtime_error("CONTEXT_LIMIT");
    auto cp=llama_context_default_params();
    cp.n_ctx=MAX_CONTEXT;cp.n_batch=BATCH;cp.n_ubatch=BATCH;cp.n_seq_max=1;
    cp.n_threads=4;cp.n_threads_batch=4;cp.offload_kqv=false;cp.op_offload=false;
    cp.abort_callback=abort_qa;cp.abort_callback_data=&stop;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model,cp),llama_free);
    stop.check();if(!ctx)throw std::runtime_error("NO_CONTEXT");
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_init_greedy(),llama_sampler_free);
    if(!sampler)throw std::runtime_error("NO_SAMPLER");
    for(size_t i=0;i<prompt.size();i+=BATCH){
        stop.check();int len=static_cast<int>(std::min<size_t>(BATCH,prompt.size()-i));
        if(llama_decode(ctx.get(),llama_batch_get_one(prompt.data()+i,len))!=0)throw std::runtime_error("DECODE_FAILED");
    }
    common_chat_input output;
    bool eog=false;
    for(int i=0;i<OUT;i++){
        stop.check();
        llama_token token=llama_sampler_sample(sampler.get(),ctx.get(),-1);
        if(llama_vocab_is_eog(vocab,token)){eog=true;break;}
        char piece[512];
        // Preserve parser protocol tokens in ephemeral buffer, never UI/log.
        int n=llama_token_to_piece(vocab,token,piece,sizeof(piece),0,true);
        if(n<0||n>static_cast<int>(sizeof(piece))||output.size()+n>MAX_FINAL_BYTES)
            throw std::runtime_error("OUTPUT_LIMIT");
        output.append(std::string(piece,n),token);
        if(llama_decode(ctx.get(),llama_batch_get_one(&token,1))!=0)throw std::runtime_error("DECODE_FAILED");
    }
    stop.check();
    return checked_final(*session,output,eog);
}
common_chat_msg message(const char *role,const std::string & text){
    common_chat_msg m;m.role=role;m.content=text;return m;
}
}
extern "C" JNIEXPORT void JNICALL
Java_com_musaly_jais_runtimeqa_JaisRuntimeNative_cancel(JNIEnv*,jclass){cancelled.store(true);}
extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_musaly_jais_runtimeqa_JaisRuntimeNative_runQa(JNIEnv* env,jclass,jbyteArray privatePath){
    try{
        std::unique_lock<std::mutex> lock(qa_mutex,std::try_to_lock);
        if(!lock.owns_lock()||used.exchange(true)||!privatePath||env->GetArrayLength(privatePath)<1||env->GetArrayLength(privatePath)>4096)
            throw std::runtime_error("INPUT");
        std::string path(env->GetArrayLength(privatePath),'\0');
        env->GetByteArrayRegion(privatePath,0,path.size(),reinterpret_cast<jbyte*>(path.data()));
        if(env->ExceptionCheck()||path.find('\0')!=std::string::npos)throw std::runtime_error("INPUT");
        const std::string suffix="/files/qa-jais-verified.gguf";
        if(path.size()<suffix.size()||path.compare(path.size()-suffix.size(),suffix.size(),suffix)!=0)
            throw std::runtime_error("PRIVATE_TEST_PATH");
        Stop stop{Clock::now()+std::chrono::seconds(240)};stop.check();
        std::call_once(backend_once,[]{llama_log_set(quiet_log,nullptr);llama_backend_init();});
        auto mp=llama_model_default_params();mp.n_gpu_layers=0;mp.progress_callback=progress_qa;mp.progress_callback_user_data=&stop;
        std::unique_ptr<llama_model,decltype(&llama_model_free)> model(llama_model_load_from_file(path.c_str(),mp),llama_model_free);
        stop.check();
        if(!model||llama_model_n_params(model.get())<3500000000ULL||llama_model_n_params(model.get())>5000000000ULL)
            throw std::runtime_error("MODEL_LOAD");
        // Fixed synthetic utterances only, no user/health/finance records.
        std::vector<common_chat_msg> messages{
            message("system","أنت مساعد حوار محلي. لا تدع حفظ أو تنفيذ مهام. أجب بمسودة عربية قصيرة، واسأل عند نقص المعلومات."),
            message("user","لدي ثلاثون دقيقة. أريد ترتيب الكتب ومراجعة ملاحظاتي. اقترح مسودة قصيرة.")
        };
        auto first=run_turn(model.get(),messages,stop);
        messages.push_back(message("assistant",first));
        messages.push_back(message("user","اجعل ترتيب الكتب أولاً. لا تحفظ شيئاً. ماذا تقترح؟"));
        auto second=run_turn(model.get(),messages,stop);
        stop.check();
        auto byteClass=env->FindClass("[B");
        if(!byteClass)return nullptr;
        auto out=env->NewObjectArray(2,byteClass,nullptr);
        if(!out)return nullptr;
        std::string values[]={first,second};
        for(int i=0;i<2;i++){
            auto b=env->NewByteArray(values[i].size());
            if(!b)return nullptr;
            env->SetByteArrayRegion(b,0,values[i].size(),reinterpret_cast<const jbyte*>(values[i].data()));
            if(env->ExceptionCheck())return nullptr;
            env->SetObjectArrayElement(out,i,b);env->DeleteLocalRef(b);
        }
        return out;
    }catch(...){
        if(!env->ExceptionCheck())env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),"QA_INFERENCE_HOLD");
        return nullptr;
    }
}
