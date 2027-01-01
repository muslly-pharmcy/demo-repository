#include <jni.h>
#include <llama.h>
#include <atomic>
#include <algorithm>
#include <cstdint>
#include <chrono>
#include <cstring>
#include <mutex>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>
#include "model_policy.h"

namespace {
struct Failure : std::runtime_error { using std::runtime_error::runtime_error; };
using Clock=std::chrono::steady_clock;
#ifdef MUSALY_SMALL
constexpr int CTX=4096, OUT=384, BATCH=128, MAX_BYTES=16384, MESSAGE_BYTES=9600;

#else
constexpr int CTX=1024, OUT=256, BATCH=64, MAX_BYTES=8192, MESSAGE_BYTES=2048;
constexpr uint64_t MIN_PARAMS=3500000000ULL, MAX_PARAMS=5000000000ULL;
#endif
std::mutex run_mutex;
std::once_flag backend_once;
std::atomic<int64_t> cancelled{0};
int64_t last_ticket=0;
struct Stop {
  int64_t ticket;
  Clock::time_point deadline;
  bool expired() const { return cancelled.load()>=ticket || Clock::now()>=deadline; }
  void check() const { if(expired()) throw Failure("CANCELLED_OR_TIMEOUT"); }
};
bool abort_cb(void *u) { return static_cast<Stop*>(u)->expired(); }
bool progress_cb(float,void *u) { return !abort_cb(u); }
void quiet_log(enum ggml_log_level,const char*,void*) {}
void fail(JNIEnv *e,const char *message) {
  if(!e->ExceptionCheck()) e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),message);
}
std::string bytes(JNIEnv *e,jbyteArray a,int max) {
  if(!a) throw Failure("INVALID_INPUT");
  auto n=e->GetArrayLength(a);
  if(n<=0||n>max) throw Failure("INVALID_INPUT");
  std::string result(static_cast<size_t>(n),'\0');
  e->GetByteArrayRegion(a,0,n,reinterpret_cast<jbyte*>(result.data()));
  if(e->ExceptionCheck()||result.find('\0')!=std::string::npos) throw Failure("INVALID_INPUT");
  return result;
}
std::string array_item(JNIEnv* e,jobjectArray a,int i,int max) {
  auto item=static_cast<jbyteArray>(e->GetObjectArrayElement(a,i));
  try { auto b=bytes(e,item,max); e->DeleteLocalRef(item); return b; }
  catch(...) { if(item)e->DeleteLocalRef(item); throw; }
}
bool forbidden(const std::string &s) {
  return s.find("<|")!=std::string::npos || s.find("<think>")!=std::string::npos ||
      s.find("</think>")!=std::string::npos || s.find("/think")!=std::string::npos ||
      s.find("<tool_call>")!=std::string::npos || s.find("</tool_call>")!=std::string::npos ||
      s.find("<tool_response>")!=std::string::npos || s.find("<function=")!=std::string::npos;
}
bool ends(const std::string &s,const std::string &suffix) {
  return s.size()>=suffix.size() && s.compare(s.size()-suffix.size(),suffix.size(),suffix)==0;
}
}

extern "C" JNIEXPORT void JNICALL
Java_com_musaly_nativechat_LocalNative_cancel(JNIEnv*,jclass,jlong ticket) {
  int64_t old=cancelled.load();
  while(old<ticket && !cancelled.compare_exchange_weak(old,ticket)) {}
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_musaly_nativechat_LocalNative_generate(JNIEnv *e,jclass,jbyteArray privatePath,
    jobjectArray roles,jobjectArray messages,jlong ticket) {
  try {
    std::unique_lock<std::mutex> guard(run_mutex,std::try_to_lock);
    if(!guard.owns_lock()) throw Failure("BUSY");
    if(ticket<=0||ticket<=last_ticket) throw Failure("STALE_TICKET");
    last_ticket=ticket;
    Stop stop{ticket,Clock::now()+std::chrono::seconds(180)};
    stop.check();
    if(!roles||!messages) throw Failure("INVALID_HISTORY");
    int offset=0;
#ifdef MUSALY_SMALL
    if(e->GetArrayLength(roles)<2 || e->GetArrayLength(messages)<2 ||
       array_item(e,roles,0,16)!="system") throw Failure("SYSTEM_REQUIRED");
    const auto instruction=array_item(e,messages,0,4096);
    if(forbidden(instruction)) throw Failure("INVALID_SYSTEM");
    offset=1;
#endif
    const int n=e->GetArrayLength(roles)-offset;
    if(n<1||n>9||e->GetArrayLength(messages)!=n+offset||n%2==0)
      throw Failure("INVALID_HISTORY");
    auto path=bytes(e,privatePath,4096);
#ifdef MUSALY_SMALL
    musaly::ModelBounds bounds{};
    if(!musaly::selected_model(path,bounds)) throw Failure("UNSUPPORTED_MODEL_PIN");
#endif
    std::vector<std::string> text; text.reserve(n);
    size_t total=0;
    for(int i=0;i<n;i++){
      auto role=array_item(e,roles,i+offset,16);
      if(role!=(i%2==0?"user":"assistant")) throw Failure("INVALID_HISTORY");
      auto msg=array_item(e,messages,i+offset,MESSAGE_BYTES);
      total+=msg.size();
      if(total>MAX_BYTES||forbidden(msg)) throw Failure("INVALID_HISTORY");
      text.push_back(std::move(msg));
    }
    std::call_once(backend_once,[]{llama_log_set(quiet_log,nullptr); llama_backend_init();});
    auto mp=llama_model_default_params();
    mp.n_gpu_layers=0;
    mp.progress_callback=progress_cb;
    mp.progress_callback_user_data=&stop;
    std::unique_ptr<llama_model,decltype(&llama_model_free)> model(
      llama_model_load_from_file(path.c_str(),mp),llama_model_free);
    stop.check();
    if(!model) throw Failure("MODEL_LOAD_FAILED");
    char arch[32]={};
    if(llama_model_meta_val_str(model.get(),"general.architecture",arch,sizeof(arch))<=0)
      throw Failure("UNSUPPORTED_MODEL");
#ifdef MUSALY_SMALL
    if(!musaly::accepts(bounds,arch,llama_model_n_params(model.get()),
                       llama_model_has_encoder(model.get()),llama_model_has_decoder(model.get())))
      throw Failure("UNSUPPORTED_MODEL");
#else
    if(std::string(arch)!="qwen3" || llama_model_has_encoder(model.get()) ||
        !llama_model_has_decoder(model.get()) || llama_model_n_params(model.get())<MIN_PARAMS ||
        llama_model_n_params(model.get())>MAX_PARAMS)
      throw Failure("UNSUPPORTED_MODEL");
#endif
    auto templ=llama_model_chat_template(model.get(),nullptr);
    if(!templ) throw Failure("TEMPLATE_REQUIRED");
#ifdef MUSALY_SMALL
    const char *system=instruction.c_str();
#else
    const char system[]="You are a helpful conversational assistant. Respond in the user's language. You cannot execute actions. Give only the final answer.";
#endif
    std::vector<llama_chat_message> chat{{"system",system}};
    for(int i=0;i<n;i++) chat.push_back({i%2==0?"user":"assistant",text[i].c_str()});
    std::vector<char> rendered(MAX_BYTES*2);
    auto required=llama_chat_apply_template(templ,chat.data(),chat.size(),true,rendered.data(),rendered.size());
    if(required<=0||static_cast<size_t>(required)>=rendered.size()) throw Failure("TEMPLATE_UNSUPPORTED");
    std::string prompt(rendered.data(),required);
    // Qwen3.5 host qualification: verify the actual renderer matches the plain
    // text/no-tools form in the official Qwen3.5 chat_template.jinja before enabling
    // its documented enable_thinking=false suffix. Keep this out of normal APKs.
#ifdef MUSALY_QWEN35_QA
    if(std::string(bounds.arch)=="qwen35") {
      auto trim_ascii=[](const std::string& value) {
        const auto first=value.find_first_not_of(" \t\r\n");
        const auto last=value.find_last_not_of(" \t\r\n");
        return first==std::string::npos?std::string():value.substr(first,last-first+1);
      };
      std::string expected;
      for(const auto& m:chat) {
        if(std::string(m.role)!="system"&&std::string(m.role)!="user"&&std::string(m.role)!="assistant")
          throw Failure("TEMPLATE_ROLE_UNSUPPORTED");
        expected+="<|im_start|>"+std::string(m.role)+"\n"+trim_ascii(m.content)+"<|im_end|>\n";
      }
      expected+="<|im_start|>assistant\n";
      if(prompt!=expected) throw Failure("QWEN35_TEMPLATE_MISMATCH");
    }
#endif
    // Strict known role boundary. Reject incompatible templates instead of guessing.
    if(!ends(prompt,"<|im_start|>assistant\n")) throw Failure("TEMPLATE_UNSUPPORTED");
    prompt += "<think>\n\n</think>\n\n";
    auto vocab=llama_model_get_vocab(model.get());
    if(!vocab) throw Failure("TOKENIZER_UNAVAILABLE");
    std::vector<llama_token> tokens(CTX-OUT);
    int nt=llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),tokens.size(),false,true);
    if(nt<=0||nt>CTX-OUT) throw Failure("CONTEXT_LIMIT");
    auto cp=llama_context_default_params();
    cp.n_ctx=CTX;cp.n_batch=BATCH;cp.n_ubatch=BATCH;cp.n_seq_max=1;
    cp.n_threads=4;cp.n_threads_batch=4;cp.offload_kqv=false;cp.op_offload=false;
    cp.abort_callback=abort_cb;cp.abort_callback_data=&stop;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model.get(),cp),llama_free);
    stop.check();
    if(!ctx) throw Failure("CONTEXT_CREATE_FAILED");
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_init_greedy(),llama_sampler_free);
    if(!sampler) throw Failure("SAMPLER_CREATE_FAILED");
    for(int i=0;i<nt;i+=BATCH) {
      stop.check();
      int count=std::min(BATCH,nt-i);
      if(llama_decode(ctx.get(),llama_batch_get_one(tokens.data()+i,count))!=0){
        stop.check();throw Failure("DECODE_FAILED");
      }
    }
    std::string answer;
    bool ended=false;
    for(int i=0;i<OUT;i++){
      stop.check();
      llama_token token=llama_sampler_sample(sampler.get(),ctx.get(),-1);
      if(llama_vocab_is_eog(vocab,token)){ended=true;break;}
      if(llama_vocab_is_control(vocab,token)) throw Failure("UNEXPECTED_CONTROL_TOKEN");
      char piece[512];
      auto len=llama_token_to_piece(vocab,token,piece,sizeof(piece),0,false);
      if(len<0||len>static_cast<int>(sizeof(piece))||answer.size()+len>MAX_BYTES)
        throw Failure("OUTPUT_LIMIT");
      answer.append(piece,len);
      // Entire generated reply stays private and ephemeral until fully validated.
      if(forbidden(answer)) throw Failure("NON_FINAL_OUTPUT");
      if(llama_decode(ctx.get(),llama_batch_get_one(&token,1))!=0){
        stop.check();throw Failure("DECODE_FAILED");
      }
    }
    stop.check();
    if(!ended||answer.empty()||answer.find('\0')!=std::string::npos)
      throw Failure("EMPTY_OR_TRUNCATED_OUTPUT");
    auto result=e->NewByteArray(answer.size());
    if(!result) return nullptr; // JVM exception pending
    e->SetByteArrayRegion(result,0,answer.size(),reinterpret_cast<const jbyte*>(answer.data()));
    return result;
  } catch(const std::bad_alloc&) { fail(e,"NATIVE_MEMORY_EXHAUSTED"); }
    catch(const Failure &err){fail(e,err.what());}
    catch(...){fail(e,"NATIVE_FAILURE");}
  return nullptr;
}
