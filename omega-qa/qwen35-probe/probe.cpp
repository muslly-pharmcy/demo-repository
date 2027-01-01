#include <algorithm>
#include <llama.h>
#include <memory>
#include <vector>
#include <string>
#include <iostream>
#include <stdexcept>
#include <chrono>
#include <cstring>
using Clock=std::chrono::steady_clock;
void check(bool ok,const char* error){if(!ok)throw std::runtime_error(error);}
bool ends(const std::string&s,const std::string&p){return s.size()>=p.size()&&s.compare(s.size()-p.size(),p.size(),p)==0;}
int main(int argc,char** argv) {
  try {
    check(argc==2,"verified model file required");
    auto start=Clock::now();
    llama_backend_init();
    auto mp=llama_model_default_params(); mp.n_gpu_layers=0; 
    std::unique_ptr<llama_model,decltype(&llama_model_free)> model(llama_model_load_from_file(argv[1],mp),llama_model_free);
    check(bool(model),"actual model load failed");
    char arch[32]={};
    check(llama_model_meta_val_str(model.get(),"general.architecture",arch,sizeof(arch))>0&&std::string(arch)=="qwen35","architecture mismatch");
    auto n=llama_model_n_params(model.get());
    check(n>=8000000000ULL&&n<=11000000000ULL,"parameter bounds mismatch");
    check(!llama_model_has_encoder(model.get())&&llama_model_has_decoder(model.get()),"decoder execution incompatible");
    std::cout<<"PASS exact 9B weights load CPU; architecture "<<arch<<"; parameters "<<n<<"; elapsed seconds "<<std::chrono::duration<double>(Clock::now()-start).count()<<std::endl;
    auto templ=llama_model_chat_template(model.get(),nullptr);check(templ,"missing model template");
    llama_chat_message chat[]={{"system","أجب بالعربية باختصار."},{"user","ما أول مهمة اليوم؟"}};
    std::vector<char> rendered(16384);
    auto required=llama_chat_apply_template(templ,chat,2,true,rendered.data(),rendered.size());
    check(required>0&&size_t(required)<rendered.size(),"native template renderer failed");
    std::string prompt(rendered.data(),required);
    check(prompt.find("أجب بالعربية")!=std::string::npos&&prompt.find("ما أول مهمة")!=std::string::npos,"template lost synthetic message");
    const char* suffix=ends(prompt,"<|im_start|>assistant\n")?"assistant-only":
      ends(prompt,"<|im_start|>assistant\n<think>\n")?"open-reasoning":
      ends(prompt,"<|im_start|>assistant\n<think>\n\n</think>\n\n")?"closed-reasoning":"other";
    std::cout<<"ACTUAL template suffix category: "<<suffix<<"; bytes "<<prompt.size()<<std::endl;
    auto vocab=llama_model_get_vocab(model.get());check(vocab!=nullptr,"tokenizer unavailable");
    std::vector<llama_token> tokens(3072);
    int nt=llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),tokens.size(),false,true);
    check(nt>0&&nt<=3072,"tokenizer failed");
    llama_context_params cp=llama_context_default_params();cp.n_ctx=4096;cp.n_batch=128;cp.n_ubatch=128;cp.n_seq_max=1;
    cp.n_threads=4;cp.n_threads_batch=4;cp.offload_kqv=false;cp.op_offload=false;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model.get(),cp),llama_free);
    check(bool(ctx),"context creation failed");
    for(int i=0;i<nt;i+=128){
      int count=std::min(128,nt-i);
      check(llama_decode(ctx.get(),llama_batch_get_one(tokens.data()+i,count))==0,"prefill failed");
    }
    std::cout<<"PASS genuine tokenizer and prefill; token count "<<nt<<std::endl;
    std::cout<<"LIMIT: host CPU compatibility only; generation, template semantic alignment, Arabic quality and physical phone unverified. No profile activation."<<std::endl;
    return 0;
  }catch(const std::exception& e){std::cerr<<e.what()<<std::endl;return 1;}
}