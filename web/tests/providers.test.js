import test from "node:test";
import assert from "node:assert/strict";
import { AssistantApiClient, MediaGenerationClient } from "../src/core/providers.js";
function response(data,ok=true,status=200){return{ok,status,json:async()=>data};}
test("assistant client sends bounded history and department preferences",async()=>{
 let request;const client=new AssistantApiClient({endpoint:"https://project.supabase.co/functions/v1/chat",tokenProvider:async()=>"session-token",publishableKey:"sb_publishable_public",fetchImpl:async(url,options)=>{request={url,options};return response({reply:"Hello",provider:"google",model:"gemini-3-flash-preview"});}});
 const result=await client.sendMessage({message:"Hi",history:[{role:"user",content:"Hi"}],department:"coding",preferredProvider:"deepseek"});
 const body=JSON.parse(request.options.body);assert.equal(result.reply,"Hello");assert.equal(body.department,"coding");assert.equal(body.preferred_provider,"deepseek");assert.equal(request.options.headers.Authorization,"Bearer session-token");assert.deepEqual(body.messages,[{role:"user",content:"Hi"}]);await assert.rejects(()=>client.sendMessage({message:" "}),/1–12000/);
});
test("assistant settings actions use authenticated server requests",async()=>{
 const bodies=[];const client=new AssistantApiClient({endpoint:"/functions/v1/chat",tokenProvider:async()=>"token",fetchImpl:async(url,options)=>{bodies.push(JSON.parse(options.body));return response({settings:{department:"coding",preferred_provider:"deepseek"},providers:[]});}});
 await client.getSettings();await client.saveSettings({department:"coding",preferredProvider:"deepseek"});assert.equal(bodies[0].action,"get_settings");assert.equal(bodies[1].action,"save_settings");
});
test("media client maps image and Fish Audio voice outputs to downloadable blobs",async()=>{
 let request;const client=new MediaGenerationClient({endpoint:"https://project.supabase.co/functions/v1/media",tokenProvider:async()=>"token",fetchImpl:async(url,options)=>{request={url,options};const body=JSON.parse(options.body);return body.action==="generate_image"?response({image_base64:"aGVsbG8=",mime_type:"image/png"}):response({audio_base64:"aGVsbG8=",mime_type:"audio/mpeg"});}});
 const image=await client.generate({kind:"image",prompt:"A blue nebula"});assert.equal(JSON.parse(request.options.body).action,"generate_image");assert.equal(image.mimeType,"image/png");assert.match(image.url,/^blob:/);
 const voice=await client.generate({kind:"audio",prompt:"Hello"});assert.equal(JSON.parse(request.options.body).action,"generate_voice");assert.equal(voice.mimeType,"audio/mpeg");assert.equal(voice.filename,"vexora-voice.mp3");
});
test("media client rejects missing session before calling provider",async()=>{
 const client=new MediaGenerationClient({endpoint:"/functions/v1/media",tokenProvider:async()=>null,fetchImpl:async()=>{throw new Error("must not call");}});
 await assert.rejects(()=>client.generate({kind:"image",prompt:"x"}),/Sign in/);
});
test("provider clients reject insecure endpoints",()=>{assert.throws(()=>new AssistantApiClient({endpoint:"http://unsafe.example/api"}),/HTTPS/);assert.throws(()=>new MediaGenerationClient({endpoint:"//unsafe.example/api"}),/HTTPS/);});
