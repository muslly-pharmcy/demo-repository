cmake_minimum_required(VERSION 3.31.5)
project(musaly_profiles LANGUAGES C CXX)
set(BRIDGE "${CMAKE_CURRENT_LIST_DIR}/../../../../../musaly-secretary-native-generation-probe/app/src/main/cpp")
set(MUSALY_SMALL ON)
add_subdirectory("${BRIDGE}" bridge)
# Keep the pinned bridge and its cancellation, tokenizer and role checks in one place.
# Specialize only this module. Fail configure if the shared contract changes.
file(READ "${BRIDGE}/local_dialogue.cpp" source)
function(specialize before after)
  string(FIND "${source}" "${before}" pos)
  if(pos EQUAL -1)
    message(FATAL_ERROR "Shared JNI source changed, review profile contract")
  endif()
  string(REPLACE "${before}" "${after}" source "${source}")
  set(source "${source}" PARENT_SCOPE)
endfunction()
specialize("n>9" "n>17")
specialize("cp.n_threads=4;cp.n_threads_batch=4;" "cp.n_threads=cp.n_threads_batch=std::clamp((int)std::thread::hardware_concurrency()-1,1,4);")
specialize("llama_model_n_params(model.get())<MIN_PARAMS ||\n        llama_model_n_params(model.get())>MAX_PARAMS"
  "!matches_profile(path,llama_model_n_params(model.get()))")
file(READ "${CMAKE_CURRENT_LIST_DIR}/sampling.inc" sampling)
specialize("std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_init_greedy(),llama_sampler_free);" "${sampling}")
set(extra [=[
#include <thread>
#include <string>
#include <cstdint>
static bool matches_profile(const std::string& path, uint64_t size) {
  auto name=path.substr(path.find_last_of('/')+1);
  if(name.rfind("qwen3-06b-q8-",0)==0) return size>=500000000ULL && size<=850000000ULL;
  if(name.rfind("qwen3-4b-q4-k-m-",0)==0) return size>=3500000000ULL && size<=5000000000ULL;
  return false;
}
]=])
file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/profiles.cpp" "${extra}\n${source}")
set_property(TARGET musaly_local_dialogue PROPERTY SOURCES "${CMAKE_CURRENT_BINARY_DIR}/profiles.cpp")
if(NOT ANDROID)
  find_package(JNI REQUIRED)
  target_include_directories(musaly_local_dialogue PRIVATE ${JNI_INCLUDE_DIRS})
endif()
