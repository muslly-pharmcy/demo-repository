// Constrain shape only. Evidence, semantics, arithmetic and consent stay in Java.
static constexpr const char *grammar=R"gbnf(root ::= "DENY" | ("CHAT|" | "ASK|") text | "PLAN" row+ | "EDIT|" index "|" edit
text ::= [^\n\r|<>]+
index ::= [1-9] [0-9]?
clock ::= [0-2] [0-9] ":" [0-5] [0-9]
duration ::= [1-9] [0-9]? [0-9]? [0-9]?
row ::= "\n" text "|" text "|" duration "|" [01] "|" clock "|" clock "|" ("0" | index)
edit ::= "minutes|" duration | "worker|" text | "priority|" [01] | ("start|" | "end|") clock
)gbnf";
std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(
    llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
if(!sampler)throw Failure("SAMPLER_CREATE_FAILED");
auto *syntax=llama_sampler_init_grammar(vocab,grammar,"root");
if(!syntax)throw Failure("GRAMMAR_UNAVAILABLE");
llama_sampler_chain_add(sampler.get(),syntax);
auto *greedy=llama_sampler_init_greedy();
if(!greedy)throw Failure("SAMPLER_CREATE_FAILED");
llama_sampler_chain_add(sampler.get(),greedy);
