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

// Volatile function references retain real compile/link dependencies. No helper
// is invoked by the sole disabled JNI entry. Model pointers never cross JNI.
using Setup=decltype(&setup_jais_session);
using Tokens=decltype(&tokenize_reviewed_prompt);
using Final=decltype(&checked_final);
Setup volatile setup_link=&setup_jais_session;
Tokens volatile tokens_link=&tokenize_reviewed_prompt;
Final volatile final_link=&checked_final;
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_musaly_jaisprobe_JaisCompileProbe_linkApi(JNIEnv*,jclass){
    // Read link references only, explicitly report not ready even if loaded.
    (void)setup_link;(void)tokens_link;(void)final_link;
    return JNI_FALSE;
}
