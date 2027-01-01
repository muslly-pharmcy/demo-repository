#include "model_policy.h"
#include <cassert>
#include <iostream>
int main(){
    musaly::ModelBounds b{};
    assert(musaly::selected_model("/private/qwen3-06b-q8-9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031.gguf",b));
    assert(musaly::accepts(b,"qwen3",600000000,false,true));
    assert(!musaly::accepts(b,"qwen3",4000000000ULL,false,true));
    assert(musaly::selected_model("/private/qwen3-4b-q4-k-m-7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5.gguf",b));
    assert(musaly::accepts(b,"qwen3",4000000000ULL,false,true));
    assert(!musaly::accepts(b,"qwen3",600000000,false,true));
    assert(!musaly::accepts(b,"qwen35",4000000000ULL,false,true));
    assert(!musaly::accepts(b,"qwen3",8000000000ULL,false,true));
    assert(!musaly::accepts(b,"qwen3",4000000000ULL,true,true));
    assert(!musaly::accepts(b,"qwen3",4000000000ULL,false,false));
    assert(!musaly::selected_model("/private/Qwen3-4B-Q4_K_M.gguf",b));
    assert(!musaly::selected_model("/private/qwen3-4b-q4-k-m-7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5.gguf.partial",b));
    std::cout<<"PASS 12 pin/architecture/range/encoder-decoder assertions\n";
}