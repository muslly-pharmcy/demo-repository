#pragma once
#include <cstdint>
#include <string>
namespace musaly {
struct ModelBounds { const char* arch; uint64_t min, max; };
inline bool selected_model(const std::string& path, ModelBounds& bounds) {
    const auto file=path.substr(path.find_last_of('/')+1);
    if(file=="qwen3-06b-q8-9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031.gguf") {
        bounds={"qwen3",500000000ULL,850000000ULL}; return true;
    }
    if(file=="qwen3-4b-q4-k-m-7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5.gguf") {
        bounds={"qwen3",3500000000ULL,5000000000ULL}; return true;
    }
#ifdef MUSALY_QWEN35_QA
    // Only host qualification; normal APK build cannot select this model yet.
    if(file=="qwen35-9b-q4-k-m-03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8.gguf") {
        bounds={"qwen35",8000000000ULL,11000000000ULL}; return true;
    }
#endif
    return false;
}
inline bool accepts(const ModelBounds& bounds,const std::string& architecture,uint64_t parameters,bool encoder,bool decoder) {
    return architecture==bounds.arch && parameters>=bounds.min && parameters<=bounds.max && !encoder && decoder;
}
}
