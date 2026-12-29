# Candidate 2: Falcon-H1-3B-Instruct (general multilingual, NOT Falcon-H1-Arabic)
Official TII model card lists Arabic and official GGUF support: https://huggingface.co/tiiuae/Falcon-H1-3B-Instruct-GGUF/blob/main/README.md
Official architecture: https://falconllm.tii.ae/falcon-h1.html
Publisher license: https://falconllm.tii.ae/falcon-terms-and-conditions.html (Falcon license, not Apache-2.0). Use only nonpublic local synthetic evaluation, not a hosted user-facing service or redistributing model weights. Review license obligations before any release.
Model repository revision: 18cc9812739f6040f795ddf9d92c9da9a8551572, verified publisher tree commit. Q4_K_M artifact SHA256 and exact byte count from official public file raw pointer: https://huggingface.co/tiiuae/Falcon-H1-3B-Instruct-GGUF/raw/main/Falcon-H1-3B-Instruct-Q4_K_M.gguf
1888612384 bytes; SHA256 1926265eab19b0e47f0c2739e499a18e388373a616d71a218b924d5b95bdf702. Download pinned revision only, require exact hash and size, fail closed.
Pinned llama.cpp a7a98e0fffed794396b3fbad4dcdbbc184963645 src/llama-arch.cpp contains LLM_ARCH_FALCON_H1. Actual load and generation remain to test.
Arabic-specific Falcon-H1-Arabic 3B is promising per https://falcon-lm.github.io/blog/falcon-h1-arabic/ but no verified public official GGUF artifact found. Do not mislabel this general model as Arabic-specialized. Use identical 8-turn corpus/rubric to Qwen; no private data, auto-planning, phone operation or provider. All 8 final turns + >=22/24 manual rubric, critical language/context/honesty. No release from a successful CI alone.
