export type Department = "chat" | "coding";
type ProviderId = "google" | "openai" | "groq" | "sambanova" | "openrouter" | "cloudflare" | "cohere" | "deepseek";
type ChatMessage = { role: string; parts: { text?: string; inlineData?: { mimeType: string; data: string } }[] };
type ToolDecl = { functionDeclarations: Array<{name:string;description:string;parameters:Record<string,unknown>}> };
type Provider = { id:ProviderId; label:string; secretNames:string[]; endpoint:string; adapter:string; models:Partial<Record<Department,string>>; priority:Partial<Record<Department,number>>; freeTier:string; deepPriority?:number; codingFixPriority?:number; codingRole?:string; autoEligible:boolean; costClass:string };
const providers: Provider[] = [
  {id:"google",label:"Google Gemini",secretNames:["GEMINI_API_KEY_LITE","GEMINI_API_KEY_2"],endpoint:"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent",adapter:"gemini",models:{chat:"gemini-3-flash-preview",coding:"gemini-3-flash-preview"},autoEligible:true,costClass:"free-tier",priority:{chat:1,coding:1},deepPriority:3,codingFixPriority:4,codingRole:"coding_model",freeTier:"Google AI Studio quota varies by model and account."},
  {id:"openai",label:"OpenAI",secretNames:["VEXORA_AI_OPENAI_3"],endpoint:"https://api.openai.com/v1/responses",adapter:"responses",models:{chat:"gpt-6-luna",coding:"gpt-6-luna"},autoEligible:false,costClass:"paid",priority:{chat:8,coding:2},deepPriority:1,codingFixPriority:2,codingRole:"coding_model",freeTier:"No general free API tier is assumed; usage may be billable."},
  {id:"groq",label:"Groq",secretNames:["GROQ_API_KEY_4"],endpoint:"https://api.groq.com/openai/v1/chat/completions",adapter:"chat",models:{chat:"openai/gpt-oss-120b"},autoEligible:true,costClass:"free-tier",priority:{chat:2},deepPriority:6,freeTier:"Developer-tier rate limits and model availability vary."},
  {id:"sambanova",label:"SambaNova",secretNames:["SAMBANOVA_API_KEY_5"],endpoint:"https://api.sambanova.ai/v1/chat/completions",adapter:"chat",models:{chat:"GLM-5.3"},autoEligible:false,costClass:"credit-based",priority:{chat:5},deepPriority:5,freeTier:"Model access and usage limits depend on current account terms."},
  {id:"openrouter",label:"OpenRouter",secretNames:["OPENROUTER_API_KEY_6"],endpoint:"https://openrouter.ai/api/v1/chat/completions",adapter:"chat",models:{chat:"openrouter/free",coding:"recursive/flint-v1.1:free"},autoEligible:true,costClass:"free-router",priority:{chat:6,coding:4},deepPriority:4,codingFixPriority:1,codingRole:"code_fixer",freeTier:"Free variants and provider availability are dynamic."},
  {id:"cloudflare",label:"Cloudflare Workers AI",secretNames:["CLOUDFLARE_API_TOKEN_7","CLOUDFLARE_ACCOUNT_ID"],endpoint:"https://api.cloudflare.com/client/v4/accounts/{account_id}/ai/v1/chat/completions",adapter:"chat",models:{chat:"@cf/openai/gpt-oss-120b"},autoEligible:false,costClass:"free-quota-then-paid",priority:{chat:4},deepPriority:7,freeTier:"Free daily allocation may apply; model pricing can apply after quota, so automatic routing is disabled to avoid surprise charges."},
  {id:"cohere",label:"Cohere",secretNames:["COHERE_API_KEY_8"],endpoint:"https://api.cohere.com/v2/chat",adapter:"cohere",models:{chat:"command-a-plus-05-2026"},autoEligible:true,costClass:"trial-limited",priority:{chat:7},deepPriority:8,freeTier:"Trial access is limited; model usage may be billable."},
  {id:"deepseek",label:"DeepSeek",secretNames:["DEEPSEEK_API_KEY_9"],endpoint:"https://api.deepseek.com/chat/completions",adapter:"chat",models:{chat:"deepseek-flash",coding:"deepseek-v4-pro"},autoEligible:false,costClass:"paid",priority:{chat:3,coding:3},deepPriority:2,codingFixPriority:3,codingRole:"coding_model",freeTier:"API usage is account/credit based; no free quota is assumed."}
];
const secret = (name:string) => Deno.env.get(name) ?? "";
const hasSecrets = (p:Provider) => p.id === "google" ? p.secretNames.some(name => !!secret(name)) : p.secretNames.every(name => !!secret(name));
function normalizeSchema(value:any):any {
  if(Array.isArray(value)) return value.map(normalizeSchema);
  if(value && typeof value === "object") return Object.fromEntries(Object.entries(value).map(([key,item]) => [key,key === "type" && typeof item === "string" ? item.toLowerCase() : normalizeSchema(item)]));
  return value;
}
const toolList = (tools:ToolDecl) => tools.functionDeclarations.map(fn => ({
  type:"function", function:{name:fn.name,description:fn.description,parameters:normalizeSchema(fn.parameters)}
}));
function openAiMessages(system:string,messages:ChatMessage[]) {
  return [{role:"system",content:system},...messages.map(m=>({role:m.role==="model"?"assistant":m.role,content:m.parts.map(p=>p.text).join("")}))];
}
function parseOpenAiTools(message:any) {
  const call=message?.tool_calls?.[0]?.function;
  if(call?.name) return {function_call:{name:call.name,args:typeof call.arguments==="string"?safeJson(call.arguments):call.arguments??{}}};
  return null;
}
function safeJson(value:string) { try{return JSON.parse(value)}catch{return {}} }
async function callProvider(p:Provider,department:Department,system:string,messages:ChatMessage[],tools:ToolDecl,key:string,maxOutputTokens:number,onChunk?: (chunk:string)=>void) {
  const configuredModel=p.models[department];
  const model=p.id==="google" ? (secret("GEMINI_MODEL_LITE").trim() || configuredModel) : configuredModel;
  if(!model) throw new Error("Provider has no configured model for this department.");
  if(p.adapter==="gemini") {
    const streaming = !!onChunk && tools.functionDeclarations.length === 0;
    const endpoint = "https://generativelanguage.googleapis.com/v1beta/models/"+encodeURIComponent(model)+
      (streaming ? ":streamGenerateContent?alt=sse" : ":generateContent");
    const response=await fetch(endpoint,{
      method:"POST",headers:{"Content-Type":"application/json","x-goog-api-key":key},
      body:JSON.stringify({systemInstruction:{parts:[{text:system}]},contents:messages,tools:tools.functionDeclarations.length?[tools]:undefined,
        toolConfig:tools.functionDeclarations.length?{functionCallingConfig:{mode:"AUTO"}}:undefined,
        generationConfig:{temperature:0.65,maxOutputTokens}}),
      signal:AbortSignal.timeout(35000)
    });
    if(!response.ok) {
      const data=await response.json().catch(()=>({}));
      throw new ProviderHttpError(response.status,String(data?.error?.message??"Gemini request failed."));
    }
    if(streaming) {
      if(!response.body) throw new Error("Gemini stream body unavailable.");
      const reader=response.body.getReader();
      const decoder=new TextDecoder();
      let buffer="", reply="";
      const consume=(raw:string) => {
        const line=raw.trim();
        if(!line.startsWith("data:")) return;
        const payload=line.slice(5).trim();
        if(!payload || payload==="[DONE]") return;
        let data:any;
        try { data=JSON.parse(payload); } catch { return; }
        const parts=data?.candidates?.[0]?.content?.parts??[];
        for(const part of parts) if(typeof part?.text==="string" && part.text) {
          reply+=part.text;
          onChunk(part.text);
        }
      };
      while(true) {
        const {value,done}=await reader.read();
        if(done) break;
        buffer+=decoder.decode(value,{stream:true});
        const lines=buffer.split("\n"); buffer=lines.pop()??"";
        for(const line of lines) consume(line);
      }
      if(buffer.trim()) consume(buffer);
      if(!reply.trim()) throw new Error("Gemini returned an empty streamed response.");
      return {reply:reply.trim(),provider:p.id,model};
    }
    const data=await response.json().catch(()=>({}));
    const parts=data?.candidates?.[0]?.content?.parts??[];
    const fc=parts.find((part:any)=>part?.functionCall)?.functionCall;
    if(fc?.name) return {function_call:{name:fc.name,args:fc.args??{}},provider:p.id,model};
    const reply=parts.map((part:any)=>part?.text??"").join("").trim();
    if(!reply) throw new Error("Gemini returned an empty response.");
    return {reply,provider:p.id,model};
  }
  if(p.adapter==="responses") {
    const streaming=!!onChunk && tools.functionDeclarations.length===0;
    const response=await fetch(p.endpoint,{method:"POST",headers:{"Content-Type":"application/json",Authorization:"Bearer "+key},
      body:JSON.stringify({model,instructions:system,input:messages.map(m=>({role:m.role==="model"?"assistant":m.role,content:m.parts.map(x=>x.text??"").join("")})),
        tools:tools.functionDeclarations.map(fn=>({type:"function",name:fn.name,description:fn.description,parameters:normalizeSchema(fn.parameters),strict:false})),max_output_tokens:maxOutputTokens,...(streaming?{stream:true}:{})}),
      signal:AbortSignal.timeout(35000)});
    if(!response.ok) {
      const data=await response.json().catch(()=>({}));
      throw new ProviderHttpError(response.status,String(data?.error?.message??"OpenAI request failed."));
    }
    if(streaming) {
      if(!response.body) throw new Error("OpenAI stream body unavailable.");
      const reader=response.body.getReader(), decoder=new TextDecoder();
      let buffer="", reply="";
      const consume=(line:string) => {
        if(!line.startsWith("data:")) return;
        const payload=line.slice(5).trim();
        if(!payload || payload==="[DONE]") return;
        let event:any; try { event=JSON.parse(payload); } catch { return; }
        const delta=event?.type==="response.output_text.delta" ? event.delta : "";
        if(typeof delta==="string" && delta) { reply+=delta; onChunk(delta); }
      };
      while(true) {
        const {value,done}=await reader.read(); if(done) break;
        buffer+=decoder.decode(value,{stream:true});
        const lines=buffer.split("\n"); buffer=lines.pop()??"";
        for(const line of lines) consume(line);
      }
      if(buffer.trim()) consume(buffer);
      if(!reply.trim()) throw new Error("OpenAI returned an empty streamed response.");
      return {reply:reply.trim(),provider:p.id,model};
    }
    const data=await response.json().catch(()=>({}));
    const call=data?.output?.find((x:any)=>x.type==="function_call");
    if(call?.name) return {function_call:{name:call.name,args:safeJson(call.arguments??"{}")},provider:p.id,model};
    const reply=(data?.output??[]).filter((x:any)=>x.type==="message").flatMap((x:any)=>x.content??[]).filter((x:any)=>x.type==="output_text").map((x:any)=>x.text).join("").trim() || String(data?.output_text??"").trim();
    if(!reply) throw new Error("OpenAI returned an empty response.");
    return {reply,provider:p.id,model};
  }
  if(p.adapter==="cohere") {
    const response=await fetch(p.endpoint,{method:"POST",headers:{"Content-Type":"application/json",Authorization:"Bearer "+key},
      body:JSON.stringify({model,messages:[{role:"system",content:system},...messages.map(m=>({role:m.role==="model"?"assistant":m.role,content:m.parts.map(x=>x.text).join("")}))],
        tools:tools.functionDeclarations.map(fn=>({type:"function",function:{name:fn.name,description:fn.description,parameters:normalizeSchema(fn.parameters)}})),max_tokens:maxOutputTokens}),
      signal:AbortSignal.timeout(35000)});
    const data=await response.json().catch(()=>({}));
    if(!response.ok) throw new ProviderHttpError(response.status,String(data?.message??"Cohere request failed."));
    const call=data?.message?.tool_calls?.[0];
    if(call?.function?.name) return {function_call:{name:call.function.name,args:call.function.arguments??{}},provider:p.id,model};
    const reply=(data?.message?.content??[]).map((x:any)=>x.text??"").join("").trim();
    if(!reply) throw new Error("Cohere returned an empty response.");
    return {reply,provider:p.id,model};
  }
  const endpoint=p.id==="cloudflare"
    ? "https://api.cloudflare.com/client/v4/accounts/"+encodeURIComponent(secret("CLOUDFLARE_ACCOUNT_ID"))+"/ai/v1/chat/completions"
    : p.endpoint;
  const headers:Record<string,string>={"Content-Type":"application/json",Authorization:"Bearer "+key};
  if(p.id==="openrouter"){headers["HTTP-Referer"]="https://vexora.ai";headers["X-Title"]="VEXORA AI";}
  const streaming=!!onChunk && tools.functionDeclarations.length===0;
  const response=await fetch(endpoint,{method:"POST",headers,body:JSON.stringify({model,messages:openAiMessages(system,messages),tools:toolList(tools),tool_choice:"auto",temperature:0.65,max_tokens:1600,stream:streaming,
    ...(p.id==="deepseek"?{thinking:{type:"disabled"}}:{})}),signal:AbortSignal.timeout(35000)});
  if(!response.ok) {
    const data=await response.json().catch(()=>({}));
    throw new ProviderHttpError(response.status,String(data?.error?.message??data?.message??"Provider request failed."));
  }
  if(streaming) {
    if(!response.body) throw new Error(p.label+" stream body unavailable.");
    const reader=response.body.getReader(), decoder=new TextDecoder();
    let buffer="", reply="";
    const consume=(line:string) => {
      if(!line.startsWith("data:")) return;
      const payload=line.slice(5).trim();
      if(!payload || payload==="[DONE]") return;
      let event:any; try { event=JSON.parse(payload); } catch { return; }
      const raw=event?.choices?.[0]?.delta?.content ?? event?.delta ?? "";
      const delta=typeof raw==="string" ? raw : Array.isArray(raw) ? raw.map((part:any)=>part?.text??"").join("") : "";
      if(delta) { reply+=delta; onChunk(delta); }
    };
    while(true) {
      const {value,done}=await reader.read(); if(done) break;
      buffer+=decoder.decode(value,{stream:true});
      const lines=buffer.split("\n"); buffer=lines.pop()??"";
      for(const line of lines) consume(line);
    }
    if(buffer.trim()) consume(buffer);
    if(!reply.trim()) throw new Error(p.label+" returned an empty streamed response.");
    return {reply:reply.trim(),provider:p.id,model};
  }
  const data=await response.json().catch(()=>({}));
  const message=data?.choices?.[0]?.message??data?.result??{};
  const toolResult=parseOpenAiTools(message);
  if(toolResult) return {...toolResult,provider:p.id,model};
  const reply=String(message?.content??message?.response??data?.response??"").trim();
  if(!reply) throw new Error(p.label+" returned an empty response.");
  return {reply,provider:p.id,model};
}

type CooldownReason = "rate_limited" | "auth_error" | "server_error" | "provider_error";
type CooldownState = { until: number; reason: CooldownReason };
const providerCooldowns = new Map<string, CooldownState>();
export function clearProviderCooldownsForTest() { providerCooldowns.clear(); }
const cooldownFor = (providerId: string, secretName: string) => providerCooldowns.get(providerId + ":" + secretName);
const cooldownDuration = (status: number) => status === 429 ? 60_000 : status === 401 || status === 403 ? 300_000 : status === 404 ? 3_600_000 : status >= 500 ? 20_000 : 10_000;
const cooldownReason = (status: number): CooldownReason => status === 429 ? "rate_limited" : status === 401 || status === 403 ? "auth_error" : status >= 500 ? "server_error" : "provider_error";

export class ProviderHttpError extends Error {
  constructor(readonly status:number,message:string){super(message);this.name="ProviderHttpError";}
}
function retryable(error:unknown) {
  if(error instanceof ProviderHttpError) return error.status===408||error.status===409||error.status===425||error.status===429||error.status===401||error.status===403||error.status===404||error.status>=500;
  return true;
}
const mediaProviders = [
  {id:"pollinations",label:"Pollinations",secretNames:["POLLINATIONS_API_KEY_10"],endpoint:"https://gen.pollinations.ai/image/{prompt}",models:{image:"black-forest-labs/flux.1-schnell"},departments:["image"],priority:{image:1},autoEligible:false,costClass:"budget-limited",freeTier:"Per-key budget, permissions and expiry apply."},
  {id:"agnes",label:"Agnes AI",secretNames:["AGNES_API_KEY_11"],endpoint:"https://apihub.agnes-ai.com/v1/videos",models:{video:"agnes-video-2.5-flash"},departments:["video"],priority:{video:1},autoEligible:true,costClass:"limited-free",freeTier:"Limited-time free 720P offer; queue availability can vary."},
  {id:"fish_audio",label:"Fish Audio",secretNames:["FISH_AUDIO_API_KEY_12"],endpoint:"https://api.fish.audio/v1/tts",models:{voice:"s3-pro-free"},departments:["voice"],priority:{voice:1},autoEligible:true,costClass:"free",freeTier:"S3 Pro free developer-tier access; check current account quota and terms."}
];
export function getProviderRegistry() {
  const chat = providers.map(p=>{
    const keys=p.secretNames.filter(n=>n!=="CLOUDFLARE_ACCOUNT_ID");
    const cooling=keys.map(name=>cooldownFor(p.id,name)).filter((state):state is CooldownState=>!!state && state.until>Date.now());
    const active=hasSecrets(p);
    return {id:p.id,name:p.label,secret_names:p.secretNames,model_ids:p.models,departments:Object.keys(p.priority),endpoint:p.endpoint,active,
      status:!active?"inactive":cooling.length===keys.length?"cooldown":"active",
      cooldown_until:cooling.length?new Date(Math.min(...cooling.map(state=>state.until))).toISOString():null,
      cooldown_reason:cooling[0]?.reason??null,free_tier:p.freeTier,priority:p.priority,deep_priority:p.deepPriority??null,
      coding_role:p.codingRole??null,auto_eligible:p.autoEligible,cost_class:p.costClass,backup_order:p.priority};
  });
  const media = mediaProviders.map(p=>{
    const active=p.secretNames.every(name=>!!secret(name));
    return {id:p.id,name:p.label,secret_names:p.secretNames,model_ids:p.models,departments:p.departments,endpoint:p.endpoint,
      active,status:active?"active":"inactive",free_tier:p.freeTier,priority:p.priority,backup_order:p.priority,auto_eligible:p.autoEligible,cost_class:p.costClass};
  });
  return [...chat,...media];
}
export type ProviderControl = { enabled?: boolean; auto_enabled?: boolean; priority?: number; daily_request_limit?: number | null };
const argumentsVisionGuard = (providerId:string, requireVision:boolean) => requireVision && providerId !== "google";
export async function routeChat({department="chat",preferredProvider="auto",taskMode="quick",system,messages,tools,providerControls={},usageToday={},maxOutputTokens=1600,requireVision=false,onChunk}:{department:Department;preferredProvider?:string;taskMode?:"quick"|"deep"|"code_fix";system:string;messages:ChatMessage[];tools:ToolDecl;providerControls?:Record<string,ProviderControl>;usageToday?:Record<string,number>;maxOutputTokens?:number;onChunk?:(chunk:string)=>void;requireVision?:boolean}) {
  const priorityFor=(p:Provider)=>department==="coding"&&taskMode==="code_fix"?(p.codingFixPriority??p.priority[department]??999):department==="chat"&&taskMode==="deep"?(p.deepPriority??p.priority[department]??999):(p.priority[department]??999);
  const allowed=providers.filter(p=>(!argumentsVisionGuard(p.id, requireVision)) && p.priority[department]!==undefined && providerControls[p.id]?.enabled!==false && (p.autoEligible && providerControls[p.id]?.auto_enabled!==false || p.id===preferredProvider) && (providerControls[p.id]?.daily_request_limit==null || (usageToday[p.id]??0)<providerControls[p.id]!.daily_request_limit!)).sort((a,b)=>(providerControls[a.id]?.priority??priorityFor(a))-(providerControls[b.id]?.priority??priorityFor(b)));
  if(preferredProvider!=="auto") {
    const selected=allowed.find(p=>p.id===preferredProvider);
    if(!selected) throw new Error("Selected provider is not compatible with the "+department+" department.");
    allowed.splice(allowed.indexOf(selected),1);allowed.unshift(selected);
  }
  const attempts:string[]=[];
  let streamedAny = false;
  const emitChunk = onChunk ? (chunk:string) => { streamedAny = true; onChunk(chunk); } : undefined;
  for(const p of allowed) {
    const keys=p.secretNames.filter(name=>name!=="CLOUDFLARE_ACCOUNT_ID").map(name=>({name,key:secret(name)})).filter(entry=>!!entry.key);
    if(!hasSecrets(p)||keys.length===0) continue;
    let attempt=0;
    for(const entry of keys) {
      attempt++;
      const cooling=cooldownFor(p.id,entry.name);
      if(cooling && cooling.until>Date.now()) { attempts.push(p.id+": cooldown"); continue; }
      try {
        const result=await callProvider(p,department,system,messages,tools,entry.key,maxOutputTokens,emitChunk);
        providerCooldowns.delete(p.id+":"+entry.name);
        return {...result,fallbacks:attempts};
      } catch(error) {
        if (streamedAny) throw error;
        const status=error instanceof ProviderHttpError?error.status:0;
        attempts.push(p.id+": "+(status||"network_error"));
        const duration=cooldownDuration(status);
        providerCooldowns.set(p.id+":"+entry.name,{until:Date.now()+duration,reason:cooldownReason(status)});
        console.error("ai_provider_attempt_failed",{provider:p.id,department,status,attempt,cooldown_ms:duration});
        if(!retryable(error)) break;
      }
    }
  }
  const error=new Error("No compatible AI provider is currently available for the "+department+" department.");
  (error as any).code="NO_COMPATIBLE_PROVIDER";
  (error as any).attempts=attempts;
  throw error;
}
