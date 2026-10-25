import { bannerConfig } from './banner-config'
import { createEffectScope } from './effectScope'
export function mountHomepage(root) {
const scope=createEffectScope(root);const document=scope.document;const window=scope.window;window.CinemaBannerConfig=bannerConfig;
try {
/* Pure timeline helpers, shared by playback and verification. */
(function(scope){
 const clamp=(x,a,b)=>Math.max(a,Math.min(b,x));
 const escape=text=>String(text??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const lines=items=>items.map(escape).join('<br>');
 function titleIndexAt(time,timing,count){if(!count)return -1;return clamp(Math.floor((time-timing.introReveal)/(timing.titleEntrance+timing.titleStagger+timing.titleHold)),0,count-1)}
 function colorsAt(frames,time){
  if(!frames?.length)return null;
  let lo=0,hi=frames.length-1;
  while(lo<hi){const mid=Math.ceil((lo+hi)/2);if(frames[mid].time<=time)lo=mid;else hi=mid-1}
  const a=frames[lo],b=frames[Math.min(lo+1,frames.length-1)],p=b.time===a.time?0:clamp((time-a.time)/(b.time-a.time),0,1);
  return Object.fromEntries(['left','right','bottom'].map(key=>[key,a[key].map((n,i)=>Math.round(n+(b[key][i]-n)*p))]));
 }
 function pulseAt(cues,time){return clamp((cues||[]).reduce((sum,c)=>{const p=(time-c.start)/c.duration;return sum+(p>=0&&p<=1?Math.sin(p*Math.PI)**2*c.strength:0)},0),0,.35)}

 function sceneEffectsAt(events,time){
  const state={gain:1,wash:0,sweep:0,position:0,color:[255,130,50],origin:[50,100],active:[]};let colorWeight=0,mix=[0,0,0];
  for(const event of events||[]){
   if(time<event.start||time>=event.end)continue;
   const duration=event.end-event.start,attack=Math.min(event.attack??.2,duration/2),release=Math.min(event.release??.3,duration/2);
   const ease=x=>{x=clamp(x,0,1);return x*x*(3-2*x)};
   const envelope=ease((time-event.start)/Math.max(.001,attack))*ease((event.end-time)/Math.max(.001,release));
   const weight=envelope*clamp(event.strength??0,0,.4);
   state.active.push(event.id);
   if(event.type==='dim'){state.gain-=weight;continue}
   state.gain+=event.type==='bloom'?weight:weight*.3;
   state.wash+=event.type==='sweep'?weight*.25:weight;
   if(event.type==='sweep'){state.sweep=weight;state.position=(time-event.start)/duration;state.direction=event.side==='right'?-1:1}
   const origin=event.side==='left'?[0,50]:event.side==='right'?[100,50]:[50,100];
   if(weight>0){for(let i=0;i<3;i++)mix[i]+=(event.color??state.color)[i]*weight;colorWeight+=weight;state.origin=origin}
  }
  if(colorWeight)state.color=mix.map(n=>Math.round(n/colorWeight));
  state.gain=clamp(state.gain,.45,1.4);state.wash=clamp(state.wash,0,.4);return state;
 }
 const api={escape,lines,titleIndexAt,colorsAt,pulseAt,sceneEffectsAt};scope.CinemaBannerCore=api;

})(typeof window!=='undefined'?window:globalThis);

/* Read only 48×27 pixels, at 8 Hz. The hero's existing clock owns this module. */
(()=>{
 const hero=document.querySelector('.hero'),root=hero,sound=document.querySelector('#sound'),roomGlow=document.querySelector('.video-room-glow');
 const values={},shared=new Set(['--video-left','--video-right','--video-bottom','--video-light-on','--video-cue','--scene-gain']);
 function write(key,value){value=String(value);if(values[key]===value)return;values[key]=value;root.style.setProperty(key,value);if(shared.has(key))roomGlow.style.setProperty(key,value)}
 let revision=0,lastEffect=0,processedVideo=null,processedTime=-1,processedStage='',processedRevision=-1;
 const config=window.CinemaBannerConfig,settings=config.ambient,core=window.CinemaBannerCore,timelines={},effectTracks={};
 for(const [key,media] of Object.entries(config.media)){if(media.timeline)scope.fetch(media.timeline).then(r=>{if(!r.ok)throw Error('Timeline unavailable');return r.json()}).then(data=>{if(data.version!==1||!Array.isArray(data.frames)||!data.frames.length)throw Error('Invalid timeline');let previous=-1;for(const frame of data.frames){if(!Number.isFinite(frame.time)||frame.time<previous||!['left','right','bottom'].every(k=>Array.isArray(frame[k])&&frame[k].length===3&&frame[k].every(n=>Number.isFinite(n)&&n>=0&&n<=255)))throw Error('Invalid color frame');previous=frame.time}timelines[key]=data.frames;revision++}).catch(()=>{ /* Automatic live sampling fallback. */ })}
 for(const [key,media] of Object.entries(config.media)){
  if(media.effects)scope.fetch(media.effects).then(r=>{if(!r.ok)throw Error('Effects unavailable');return r.json()}).then(data=>{
   if(data.version!==1||!Array.isArray(data.events))throw Error('Invalid effect timeline');
   const valid=data.events.every(e=>typeof e.id==='string'&&Number.isFinite(e.start)&&e.start>=0&&Number.isFinite(e.end)&&e.end>e.start&&['dim','bloom','wash','sweep'].includes(e.type)&&Number.isFinite(e.strength)&&e.strength>=0&&e.strength<=.4&&(!e.color||(Array.isArray(e.color)&&e.color.length===3&&e.color.every(n=>Number.isFinite(n)&&n>=0&&n<=255))));
   if(!valid)throw Error('Invalid scene event');effectTracks[key]=data;revision++;
  }).catch(()=>{effectTracks[key]={events:[],scenes:[]}});
 }
 for(const [key,color] of Object.entries(settings.fallback))write('--video-'+key,color.join(','));
 const canvas=document.createElement('canvas');canvas.width=48;canvas.height=27;
 const ctx=canvas.getContext('2d',{willReadFrequently:true});
 const reduce=matchMedia('(prefers-reduced-motion: reduce)');
 let last=0,lastVideo=null,lastMedia=-1,failed=false;
 const colors={};

 function region(data,x0,x1,y0,y1){
  let sums=[0,0,0],weight=0;
  for(let y=y0;y<y1;y++)for(let x=x0;x<x1;x++){
   const i=(y*48+x)*4,r=data[i],g=data[i+1],b=data[i+2];
   // Give saturated midtones more influence than black bars or white highlights.
   const hi=Math.max(r,g,b),lo=Math.min(r,g,b),w=.08+(hi-lo)/255;
   if(hi<16||lo>235)continue;
   sums[0]+=r*w;sums[1]+=g*w;sums[2]+=b*w;weight+=w;
  }
  if(!weight)return [16,19,28];
  const rgb=sums.map(n=>n/weight),min=Math.min(...rgb);
  return rgb.map(n=>Math.round(Math.min(230,Math.max(8,(n-min*.32)*1.65))));
 }
 window.cinemaVideoSync={tick(video,{stage,visible,muted,now}){
  const running=visible&&!document.hidden&&!video.paused&&!video.ended;
  sound.classList.toggle('is-playing',running&&!muted);
  const enabled=visible&&!document.hidden&&!reduce.matches;
  write('--video-light-on',enabled&&stage!=='fade'?'1':'0');
  if(!enabled)return;
  if(now-lastEffect<1000/30)return;lastEffect=now;
  if(processedVideo===video&&processedTime===video.currentTime&&processedStage===stage&&processedRevision===revision)return;
  processedVideo=video;processedTime=video.currentTime;processedStage=stage;processedRevision=revision;
  const key=video.dataset.bannerKey,track=effectTracks[key],effect=core.sceneEffectsAt(track?.events,video.currentTime);
  const sceneEnabled=stage!=='fade';
  write('--scene-gain',sceneEnabled?effect.gain.toFixed(3):'1');
  write('--scene-wash',sceneEnabled?effect.wash.toFixed(3):'0');
  write('--scene-sweep',sceneEnabled?effect.sweep.toFixed(3):'0');
  write('--scene-color',effect.color.join(','));write('--scene-x',effect.origin[0]+'%');write('--scene-y',effect.origin[1]+'%');
  write('--scene-travel',((effect.position*2-1)*70*(effect.direction??1))+'%');
  const activeIds=effect.active.join(',');if(hero.dataset.sceneEffects!==activeIds)hero.dataset.sceneEffects=activeIds;
  hero.dataset.videoScene=track?.scenes?.find(s=>video.currentTime>=s.start&&video.currentTime<s.end)?.label??'';
  if(now-last<1000/settings.sampleHz)return;last=now;

  const pulse=core.pulseAt(settings.cues[key],video.currentTime);
  write('--video-cue',String(pulse));
  if(video.readyState<2||(lastVideo===video&&lastMedia===video.currentTime))return;
  try{
   let targetColors=settings.mode==='timeline'?core.colorsAt(timelines[key],video.currentTime):null;
   const fromTimeline=!!targetColors;
   if(!targetColors){
    if(failed)return;
    ctx.drawImage(video,0,0,48,27);const data=ctx.getImageData(0,0,48,27).data;
    targetColors=Object.fromEntries([['left',[0,16,2,25]],['right',[32,48,2,25]],['bottom',[8,40,18,27]]].map(([name,bounds])=>[name,region(data,...bounds)]));
   }
   for(const [name,target] of Object.entries(targetColors)){colors[name]=target.map((n,i)=>Math.round((colors[name]?.[i]??n)*(1-settings.smoothing)+n*settings.smoothing));write('--video-'+name,colors[name].join(','))}
   hero.dataset.ambientMode=fromTimeline?'timeline':'live';
   lastVideo=video;lastMedia=video.currentTime;
   hero.dataset.ambientSource=video.id;
  }catch{failed=true;hero.dataset.ambientSource='fallback'}
 }};
})();

/* A cancellable two-film sequence, with a preloaded second film. */
(()=>{
 const first=document.querySelector('#heroVideo'),second=document.querySelector('#heroLoop'),veil=document.querySelector('.hero-blackout'),hero=document.querySelector('.hero'),pause=document.querySelector('#pause'),sound=document.querySelector('#sound');
 const skipButton=document.querySelector('#skipIntro');
 sound.innerHTML='<span class="equalizer" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></span>';
 const reduce=matchMedia('(prefers-reduced-motion: reduce)');
 const copy=document.querySelector('.hero-copy'),ticket=document.querySelector('#heroTicket'),front=ticket.querySelector('.ticket-face'),back=ticket.querySelector('.ticket-back');
 const originalBack=back.innerHTML;
 const copyStory=document.createElement('div');copyStory.className='hero-story-copy';copy.replaceChildren(copyStory);
 const ticketStory=document.createElement('div');ticketStory.className='hero-story-ticket';ticketStory.append(...ticket.childNodes);ticket.append(ticketStory);
 const config=window.CinemaBannerConfig,{escape:esc,lines,titleIndexAt}=window.CinemaBannerCore,timing=config.timing;
 const film=config.film,pass=film.ticket;
 for(const [key,video] of [['intro',first],['feature',second]]){
  const media=config.media[key];video.dataset.bannerKey=key;video.setAttribute('aria-label',media.label);
  if(key==='intro'){video.querySelector('source').src=media.src;video.load()}else{video.dataset.deferredSrc=media.src;video.preload='none'}if(media.poster)video.poster=media.poster;
 }
 let featurePrepared=false;
 function prepareFeature(){if(featurePrepared||scope.disposed)return;featurePrepared=true;second.preload='auto';second.querySelector('source').src=second.dataset.deferredSrc;second.load()}
 function introTicket(){
  const data=config.introTicket;
  ticket.classList.add('intro-ticket');
  front.innerHTML=`<div class="ticket-topline"><span>${esc(data.brand)}</span><span>${esc(data.edition)}</span></div><div class="intro-pass-art"><img src="${esc(data.poster)}" alt="${esc(data.posterAlt)}" decoding="sync" loading="eager"></div><div class="premiere-copy"><small>${esc(data.eyebrow)}</small><strong>${lines(data.title)}</strong><p>${lines(data.tagline)}</p></div><div class="ticket-stub"><span>CHẠM ĐỂ LẬT VÉ <b>↔</b></span><div class="barcode"></div><div class="ticket-serial"><span>${esc(data.serial)}</span><span>✦</span><span>ENJOY THE SHOW</span></div></div>`;
  front.querySelector('.intro-pass-art img').style.objectPosition=data.posterPosition;
 }
 introTicket();
 const fallback=document.querySelector('.hero-media .fallback');fallback.src=config.media.intro.poster;
 document.querySelector('#trailerDialog video').src=config.media.intro.src;
 hero.style.setProperty('--banner-fade-out',timing.fadeOut+'s');hero.style.setProperty('--banner-fade-in',timing.fadeIn+'s');hero.style.setProperty('--banner-title-in',timing.titleEntrance+'s');hero.style.setProperty('--banner-title-stagger',timing.titleStagger+'s');
 const introTitles=config.titles.map(title=>title.map(line=>typeof line==='string'?esc(line):esc(line.text)+'<em>'+esc(line.accent)+'</em>'));
 const titleMarkup=index=>'<h1>'+introTitles[index].map(line=>'<span class="title-mask"><span class="title-line">'+line+'</span></span>').join('')+'</h1><div class="title-rule" aria-hidden="true"></div>';
 copyStory.innerHTML=titleMarkup(0);

 let titleIndex=0;
 function rotateTitle(index){
  if(index===titleIndex)return;titleIndex=index;
  const outgoing=copyStory.querySelector('h1')?.cloneNode(true);
  copyStory.innerHTML=titleMarkup(index);
  copyStory.classList.add('intro-rotating');
  if(outgoing&&!reduce.matches){outgoing.className='intro-title-out';outgoing.setAttribute('aria-hidden','true');copyStory.append(outgoing);outgoing.animate([{opacity:1,transform:'translateY(0)'},{opacity:0,transform:'translateY(-18px)'}],{duration:160,easing:'ease-out'}).finished.then(()=>outgoing.remove()).catch(()=>outgoing.remove())}
 }
 // Decode once and move the same image node into the ticket; do not reload it at scene change.
 const poster=new Image();poster.alt=pass.posterAlt;poster.decoding='sync';poster.loading='eager';poster.fetchPriority='high';poster.src=pass.poster;
 const posterReady=poster.decode().then(()=>true).catch(()=>false);

 function filmContent(){
  ticket.classList.remove('intro-ticket');
  copyStory.innerHTML=`<p class="film-kicker">${esc(film.kicker)}</p><h1 class="film-heading">${lines(film.heading)}<span>${esc(film.subtitle)}</span></h1><p class="film-description">${lines(film.description)}</p><div class="title-rule" aria-hidden="true"></div>`;
  const topline=right=>`<div class="ticket-topline"><span>${esc(pass.brand)}</span><span>${esc(right)}</span></div>`;
  const stub=back=>`<div class="ticket-stub"><span>${back?'BẤM ĐỂ QUAY LẠI':'CHẠM ĐỂ LẬT VÉ'}</span>${back?'<div class="back-stub-word">CINEMA.</div>':'<div class="barcode"></div>'}<div class="ticket-serial"><span>ADMIT ONE</span><span>↔</span><span>ENJOY THE SHOW</span></div></div>`;
  front.innerHTML=topline(pass.series)+`<div class="ticket-film-art"><span class="poster-fallback" aria-hidden="true">CINEMA</span></div><div class="ticket-film-name"><small>${esc(pass.eyebrow)}</small><strong>${lines(pass.title)}</strong><span>${esc(pass.englishTitle)}</span></div>`+stub(false);
  poster.style.objectPosition=pass.posterPosition;
  if(poster.complete&&poster.naturalWidth){front.querySelector('.ticket-film-art').replaceChildren(poster)}else{poster.addEventListener('load',()=>front.querySelector('.ticket-film-art')?.replaceChildren(poster),{once:true})}
  back.innerHTML=topline(pass.englishTitle)+`<div class="ticket-main"><small>${esc(pass.eyebrow)}</small><strong>${lines(pass.title)}</strong><p>${lines(pass.backMessage)}</p><span class="ticket-arrow">✳</span><span class="ticket-edition">${esc(film.kicker)}</span></div>`+stub(true);
  ticket.classList.remove('flipped');ticket.setAttribute('aria-pressed','false');ticket.setAttribute('aria-label','Lật xem mặt sau vé phim '+film.subtitle);ticket.inert=false;ticket.classList.add('visible');hero.classList.add('hero-revealed');
 }
 function resetContent(){titleIndex=0;copyStory.classList.remove('intro-rotating');veil.classList.remove('is-revealing','is-fading');hero.classList.remove('end-fade');copyStory.innerHTML=titleMarkup(0);introTicket();back.innerHTML=originalBack;hero.style.setProperty('--story-exit','0');hero.classList.remove('film-return')}

 let active=first,stage='intro',generation=0,visible=true,userPaused=reduce.matches,muted=true;
 const update=()=>{pause.textContent=userPaused?'▷':'Ⅱ';pause.ariaLabel=userPaused?'Phát video':'Tạm dừng video';sound.classList.toggle('is-muted',muted);sound.setAttribute('aria-pressed',String(!muted));sound.ariaLabel=muted?'Bật âm thanh':'Tắt âm thanh'};
 const play=()=>{if(!scope.disposed&&!scope.blocked&&visible&&!userPaused&&!document.hidden)active.play().catch(()=>{if(!scope.disposed){userPaused=true;update()}})};
 const delay=ms=>new Promise(r=>scope.timeout(r,ms));
 async function finish(skip=false){
  if(stage!=='intro'&&!skip)return;
  skipButton.disabled=true;prepareFeature();
  stage='hold';const run=++generation;
  // Preserve the final frame before beginning the short fade.
  await delay(skip?0:timing.finalFrameHold*1000);if(scope.disposed||run!==generation)return;
  await Promise.race([posterReady,delay(1800)]);if(scope.disposed||run!==generation)return;
  stage='fade';hero.classList.add('end-fade');veil.classList.add('is-fading');hero.style.setProperty('--story-exit','1');ticket.inert=true;
  if(visible)veil.style.opacity='1';
  await delay(timing.fadeOut*1000);if(scope.disposed||run!==generation)return;
  first.pause();active=second;second.muted=muted;second.currentTime=0;
  // Decode under black; a slow connection never leaves the page black forever.
  if(second.readyState<2)await Promise.race([new Promise(r=>second.addEventListener('loadeddata',r,{once:true})),delay(2500)]);
  if(scope.disposed||run!==generation)return;
  stage='loop';if(document.activeElement===skipButton)pause.focus({preventScroll:true});skipButton.hidden=true;filmContent();hero.classList.add('is-loop');play();
  await new Promise(resolve=>scope.frame(()=>scope.frame(resolve)));if(scope.disposed||run!==generation)return;
  veil.classList.remove('is-fading');hero.classList.remove('end-fade');veil.classList.add('is-revealing');veil.style.opacity='0';hero.style.setProperty('--story-exit','0');hero.classList.add('film-return');
 }
 // Intro headings follow media time; the final frame holds before the fade.
 function syncFade(now){
  if(visible)window.cinemaVideoSync?.tick(active,{stage,visible,muted,now});
  if(stage==='intro'){
   if(visible&&!userPaused&&first.duration-first.currentTime<8)prepareFeature();
   if(first.currentTime>=timing.introReveal)rotateTitle(titleIndexAt(first.currentTime,timing,introTitles.length));

  }

 }

 first.addEventListener('ended',()=>finish());
 skipButton.onclick=()=>{if(stage==='loop')return;userPaused=false;update();finish(true)};
 second.addEventListener('error',()=>{veil.style.opacity='0';hero.classList.remove('is-loop');first.currentTime=Math.max(0,first.duration-.1)});
 pause.onclick=()=>{userPaused=!userPaused;if(userPaused)active.pause();else play();update()};
 sound.onclick=()=>{muted=!muted;first.muted=second.muted=muted;update()};
 window.cinemaHero={tick:syncFade,getActiveVideo:()=>active,pause(){userPaused=true;active.pause();update()},setVisible(value){visible=value;if(!value||scope.blocked){active.pause();veil.style.opacity='0'}else play()},restart(){skipButton.hidden=false;skipButton.disabled=false;generation++;resetContent();stage='intro';active=first;second.pause();first.currentTime=0;hero.classList.remove('is-loop');veil.style.opacity='0';userPaused=reduce.matches;play();update()}};
 scope.listen(document,'visibilitychange',()=>{if(document.hidden)active.pause();else if(!scope.blocked)play()});
 if(userPaused)first.pause();update();
})();

const $=s=>document.querySelector(s),$$=s=>document.querySelectorAll(s);const v=$('#heroVideo');const ticket=$('#heroTicket'),hero=$('.hero'),ticketHover=ticket.querySelector('.ticket-hover');
const reducedMotion=matchMedia('(prefers-reduced-motion: reduce)').matches;
let revealed=false,flipped=false;
function revealTicket(){if(revealed)return;revealed=true;hero.classList.add('hero-revealed');ticket.classList.add('visible');ticket.inert=false}
v.addEventListener('timeupdate',()=>{if(v.currentTime>=window.CinemaBannerConfig.timing.introReveal)revealTicket()});v.addEventListener('error',revealTicket);v.querySelector('source').addEventListener('error',revealTicket);
// If autoplay is blocked, still make the introduction available instead of hiding it forever.
let introFallback=scope.timeout(()=>{if(v.paused||v.readyState<2)revealTicket()},(window.CinemaBannerConfig.timing.introReveal+1)*1000);
$('#replayHero').onclick=()=>{scope.clearTimeout(introFallback);revealed=false;flipped=false;ticket.inert=true;ticket.classList.remove('visible','flipped');ticket.setAttribute('aria-pressed','false');ticket.setAttribute('aria-label','Lật xem mặt sau chiếc vé');ticketHover.style.transform='';hero.classList.remove('hero-revealed');window.cinemaHero.restart();if(reducedMotion){revealTicket();return}$('#pause').textContent='Ⅱ';introFallback=scope.timeout(()=>{if(v.paused||v.readyState<2)revealTicket()},(window.CinemaBannerConfig.timing.introReveal+1)*1000)};
ticket.onclick=()=>{flipped=!ticket.classList.contains('flipped');ticket.classList.toggle('flipped',flipped);ticket.setAttribute('aria-pressed',String(flipped));ticket.setAttribute('aria-label',flipped?'Lật về mặt trước chiếc vé':'Lật xem mặt sau chiếc vé')};ticket.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();ticket.click()}};ticket.onpointermove=e=>{if(reducedMotion||e.pointerType==='touch')return;const r=ticket.getBoundingClientRect(),x=Math.max(-.5,Math.min(.5,(e.clientX-r.left)/r.width-.5)),y=Math.max(-.5,Math.min(.5,(e.clientY-r.top)/r.height-.5));ticketHover.style.transform=`rotateY(${x*24}deg) rotateX(${-y*18}deg) translateZ(18px)`;ticket.style.setProperty('--shine-x',`${(x+.5)*100}%`);ticket.style.setProperty('--shine-y',`${(y+.5)*100}%`)};ticket.onpointerleave=()=>{ticketHover.style.transform=''};
function moveFilm(dir){window.cinemaMoveFilms?.(dir)}$('#prev').onclick=()=>moveFilm(-1);$('#next').onclick=()=>moveFilm(1);
$('#seats').innerHTML=Array.from({length:28},()=>'<div class="seat"></div>').join('');const steps=[{label:'01 / KHÔNG GIAN',title:'BƯỚC VÀO.<br><em>QUÊN THẾ GIỚI.</em>',desc:'Một khoảng tối vừa đủ để mọi câu chuyện bừng sáng. Khám phá không gian rạp được hình dung cho trải nghiệm Cinema.',tag:'KHÔNG GIAN ĐIỆN ẢNH'},{label:'02 / ÂM THANH',title:'NGHE TỪNG NHỊP.<br><em>CẢM TỪNG CẢNH.</em>',desc:'Từ tiếng thì thầm đến khoảnh khắc cao trào. Hình dung âm thanh bao quanh, đưa bạn đến gần hơn với thế giới trong phim.',tag:'ĐẮM MÌNH TRONG ÂM THANH'},{label:'03 / GHẾ NGỒI',title:'NGẢ LƯNG.<br><em>THẢ CẢM XÚC.</em>',desc:'Tìm góc nhìn yêu thích, chọn chỗ ngồi của riêng mình. Một buổi hẹn điện ảnh bắt đầu từ cảm giác thoải mái.',tag:'CHỖ NGỒI DÀNH CHO BẠN'}];let active=-1;let setStep=(i)=>{if(i===active)return;active=i;const s=steps[i];$('#expLabel').textContent=s.label;$('#expTitle').innerHTML=s.title;$('#expDescription').textContent=s.desc;$('#sceneTag').textContent=s.tag;$('.experience').dataset.scene=i;$$('[data-step]').forEach(b=>b.classList.toggle('active',+b.dataset.step===i))};function onScroll(){const el=$('#experience'),r=el.getBoundingClientRect(),range=el.offsetHeight-innerHeight;let p=Math.max(0,Math.min(.999,-r.top/range));setStep(Math.floor(p*3));if(!dragging&&!window.cinemaMotionReady)$('.room').style.transform=`rotateX(${12-p*8}deg) rotateY(${-18+p*35}deg) scale(${1+p*.12})`}let dragging=false;let startX=0,angle=0;const theater=$('#theater');theater.onpointerdown=e=>{dragging=true;startX=e.clientX;theater.setPointerCapture(e.pointerId)};theater.onpointermove=e=>{if(dragging){angle=(e.clientX-startX)*.3;$('.room').style.transform=`rotateX(12deg) rotateY(${angle}deg)`}};theater.onpointerup=()=>dragging=false;theater.onpointercancel=()=>dragging=false;$$('[data-step]').forEach(b=>b.onclick=()=>{let i=+b.dataset.step;const el=$('#experience');if(window.cinemaScrollTo)window.cinemaScrollTo(el.offsetTop+(el.offsetHeight-innerHeight)*(i/steps.length+(i===0?.07:.145)));else window.scrollTo({top:el.offsetTop+(el.offsetHeight-innerHeight)*(i/steps.length+(i===0?.07:.145)),behavior:reducedMotion?'instant':'smooth'});setStep(i)});onScroll();if(matchMedia('(prefers-reduced-motion: reduce)').matches){v.pause();revealTicket()}
// Full-width at the top; a floating pill on upward scrolling elsewhere.
(()=>{const header=document.querySelector('header'),menu=header.querySelector('.header-menu'),dropdown=document.querySelector('#headerDropdown');let lastY=Math.max(0,window.scrollY),direction=0,distance=0,headerHeight=header.offsetHeight;scope.ResizeObserver(entries=>{headerHeight=entries[0].borderBoxSize?.[0]?.blockSize||headerHeight}).observe(header);
function closeMenu(){menu.setAttribute('aria-expanded','false');header.classList.remove('menu-open');dropdown.inert=true}
menu.onclick=()=>{const open=menu.getAttribute('aria-expanded')!=='true';menu.setAttribute('aria-expanded',String(open));header.classList.toggle('menu-open',open);dropdown.inert=!open;header.classList.remove('is-hidden')};
dropdown.addEventListener('click',e=>{if(e.target.closest('a'))closeMenu()});scope.listen(document,'click',e=>{if(!header.contains(e.target))closeMenu()});scope.listen(document,'keydown',e=>{if(e.key==='Escape'&&header.classList.contains('menu-open')){closeMenu();menu.focus()}});
function updateHeader(){const y=Math.max(0,window.scrollY),delta=y-lastY;lastY=y;if(y>64)header.classList.add('is-scrolled');else if(y<=24){header.classList.remove('is-scrolled');if(innerWidth>1100)closeMenu()}
if(y<=24){header.classList.remove('is-hidden');direction=0;distance=0;return}if(Math.abs(delta)<1)return;const nextDirection=delta>0?1:-1;if(nextDirection!==direction){direction=nextDirection;distance=0}distance+=Math.abs(delta);
if(direction<0&&distance>=6)header.classList.remove('is-hidden');else if(direction>0&&distance>=18&&y>headerHeight&&!header.querySelector(':focus-visible')&&!header.classList.contains('menu-open'))header.classList.add('is-hidden')}
window.cinemaHeaderTick=updateHeader;header.addEventListener('focusin',()=>header.classList.remove('is-hidden'));updateHeader()})();

/* One animation clock. Hover is user intent, not a latch left by modal focus. */
(()=>{
 const section=document.querySelector('#films'),stage=section.querySelector('.poster-window'),track=document.querySelector('#posterTrack'),toggle=document.querySelector('#galleryMotion');
 const settings={speed:24,gap:36,curve:58,tilt:19,scrollSteps:2.8};
 const native=matchMedia('(max-width:760px), (prefers-reduced-motion: reduce)'),dialogs=[...document.querySelectorAll('dialog')];
 let cards=[],width=0,step=0,ring=0,stageHeight=0,stageWidth=0,cardHeight=0;
 let phase=0,manual=0,target=0,scrollProgress=0,scrollOffset=0,last=0,velocity=0;
 let visible=false,hovered=false,keyboardMode=false,userPaused=false,modalOpen=false,quietUntil=0,pointer=null,lastOffset=NaN;
 const positions=new WeakMap(),wrap=(x,min,length)=>((x-min)%length+length)%length+min;
 function measure(){cards=[...track.querySelectorAll('.poster')];width=cards[0]?.offsetWidth||320;step=width+settings.gap;ring=step*cards.length;stageHeight=stage.clientHeight;stageWidth=stage.clientWidth;cardHeight=cards[0]?.offsetHeight||0;lastOffset=NaN;if(native.matches||cards.length<=2){track.style.removeProperty('transform');cards.forEach(c=>c.style.removeProperty('transform'))}}
 scope.ResizeObserver(measure).observe(stage);scope.MutationObserver(measure).observe(track,{childList:true});scope.listen(native,'change',measure);document.fonts.ready.then(measure);
 scope.IntersectionObserver(entries=>{visible=entries[0].isIntersecting;if(!visible){velocity=0;hovered=false;pointer=null}},{threshold:.1}).observe(stage);
 scope.listen(document,'keydown',e=>{if(['Tab','ArrowLeft','ArrowRight'].includes(e.key))keyboardMode=true},true);
 scope.listen(document,'pointerdown',()=>keyboardMode=false,true);
 stage.addEventListener('pointerleave',()=>{hovered=false;pointer=null});
 stage.addEventListener('pointermove',e=>{if(native.matches||modalOpen)return;const card=e.target.closest('.poster');hovered=!!card;pointer=card?{card,x:e.clientX,y:e.clientY}:null});
 function syncModal(){modalOpen=dialogs.some(d=>d.open);if(modalOpen){velocity=0;pointer=null}}
 const observer=scope.MutationObserver(syncModal);dialogs.forEach(d=>{observer.observe(d,{attributes:true,attributeFilter:['open']});d.addEventListener('close',()=>{hovered=false;pointer=null;quietUntil=0;last=0;velocity=0;syncModal()})});
 scope.listen(document,'visibilitychange',()=>{last=0;velocity=0});
 toggle.onclick=()=>{userPaused=!userPaused;toggle.setAttribute('aria-pressed',String(userPaused));toggle.ariaLabel=userPaused?'Bật chuyển động dải phim':'Tạm dừng chuyển động dải phim';toggle.textContent=userPaused?'▷':'Ⅱ'};
 function state(value){if(section.dataset.galleryMotion!==value)section.dataset.galleryMotion=value}
 window.cinemaGallery={
  setScroll(p){scrollProgress=p},
  move(dir){if(native.matches){stage.scrollBy({left:dir*(width+22),behavior:matchMedia('(prefers-reduced-motion: reduce)').matches?'instant':'smooth'});return}target+=dir*step;quietUntil=performance.now()+1600},
  focusCard(card){if(native.matches||!keyboardMode)return;const x=positions.get(card);if(Number.isFinite(x))target+=x+width/2-stageWidth/2;quietUntil=performance.now()+1600},
  tick(time){const dt=last?Math.min(.05,(time-last)/1000):0;last=time;
   if(native.matches||cards.length<=2||!visible||!ring||document.hidden||modalOpen||scope.blocked){state(modalOpen?'dialog':'inactive');return}
   // Restored mouse focus must not pause playback; keyboard focus remains stationary.
   const focused=keyboardMode&&stage.contains(document.activeElement);
   const stop=hovered||focused||userPaused||time<quietUntil;
   state(userPaused?'paused':focused?'keyboard':hovered?'hover':time<quietUntil?'settling':'playing');
   velocity+=((stop?0:settings.speed)-velocity)*(1-Math.exp(-dt*(stop?18:7)));
   if(Math.abs(velocity)<.005)velocity=0;
   phase=(phase+dt*velocity)%ring;
   manual+=(target-manual)*(1-Math.exp(-dt*9));
   scrollOffset+=(scrollProgress*step*settings.scrollSteps-scrollOffset)*(1-Math.exp(-dt*12));
   if(pointer){const {card,x,y}=pointer,r=card.getBoundingClientRect();card.style.setProperty('--hover-x',String(Math.max(-1,Math.min(1,(x-r.left)/r.width*2-1))));card.style.setProperty('--hover-y',String(Math.max(-1,Math.min(1,(y-r.top)/r.height*2-1))));card.style.setProperty('--sheen-x',((x-r.left)/r.width*100)+'%');pointer=null}
   const offset=phase+manual+scrollOffset+width*.45;
   // Avoid repainting six large images when the gallery is stationary.
   if(Number.isFinite(lastOffset)&&Math.abs(offset-lastOffset)<.002)return;lastOffset=offset;
   cards.forEach((card,i)=>{const x=wrap(i*step-offset,-width-step,ring),n=Math.max(-1.5,Math.min(1.5,(x+width/2-stageWidth/2)/(stageWidth*.6)));
    const y=(stageHeight-cardHeight)/2-20+n*n*settings.curve,angle=-n*settings.tilt,roll=n*5+(i%2?1.2:-1.2);
    card.style.transform=`translate3d(${x.toFixed(3)}px,${y.toFixed(3)}px,${(35-Math.abs(n)*35).toFixed(3)}px) rotateY(${angle.toFixed(3)}deg) rotateZ(${roll.toFixed(3)}deg)`;
    const z=String(Math.round(100-Math.abs(n)*20));if(card.style.zIndex!==z)card.style.zIndex=z;positions.set(card,x);
   });
  }
 };
 measure();syncModal();
})();

/* Scroll reveal plus a bounded landing animation; no physics engine or extra rAF. */
(()=>{
 const host=document.querySelector('.experience');
 const wave=document.createElement('div');wave.className='combo-wave';wave.setAttribute('aria-hidden','true');host.prepend(wave);
 const scene=document.createElement('div');scene.className='combo-scene';scene.setAttribute('role','img');scene.setAttribute('aria-label','Combo Cinema: hộp bắp, nước và vé trên bệ trưng bày');
 scene.innerHTML=`<div class="combo-halo"></div><div class="combo-platform"></div><div class="combo-shadow"></div><div class="combo-drink"><img src="/homepage/assets/combo-drink-photo.webp" alt="" width="600" height="900"></div><div class="combo-pass"><div class="combo-pass-top"><b>CINEMA®</b><span>COMBO / 01</span></div><div class="combo-pass-photo"><img class="pass-popcorn" src="/homepage/assets/combo-popcorn-slim.webp" alt=""><img class="pass-drink" src="/homepage/assets/combo-drink-photo.webp" alt=""><span>BETTER TOGETHER.</span></div><div class="combo-pass-info"><small>CHO BUỔI HẸN ĐIỆN ẢNH</small><strong>CINEMA<br>COMBO.</strong><p>01 BẮP LỚN + 01 NƯỚC</p></div><div class="combo-pass-stub"><span>THÊM VỊ · THÊM VUI</span><i></i></div></div><div class="combo-drop"><img src="/homepage/assets/combo-popcorn-slim.webp" alt="" width="360" height="430"></div><div class="combo-spill">${Array.from({length:14},(_,i)=>`<img src="/homepage/assets/combo-kernel-photo.webp" alt="" width="26" height="26" data-kernel="${i}">`).join('')}</div><div class="combo-caption">THE PERFECT MOVIE COMPANION</div>`;
 host.append(scene);
 const products=document.createElement('div');products.className='combo-products';
 products.append(...scene.querySelectorAll('.combo-drink,.combo-pass,.combo-drop'));scene.append(products);
 const shadow=scene.querySelector('.combo-shadow'),kernels=[...scene.querySelectorAll('[data-kernel]')];
 let runCount=0,played=false,animations=[],last='',assetsReady=false,lastProgress=0,lastReduced=false,lastInView=true;
 const images=[...scene.querySelectorAll('img')];
 Promise.allSettled(images.map(img=>img.decode())).then(()=>{if(scope.disposed)return;assetsReady=true;scene.dataset.assetsReady='true';window.cinemaCombo.update(lastProgress,lastReduced,lastInView)});
 function reset(){animations.forEach(a=>{a.pausedForVisibility=false;a.cancel()});animations=[];played=false;scene.classList.remove('has-landed');[products,shadow,...kernels].forEach(el=>{el.style.removeProperty('transform');el.style.removeProperty('opacity')})}
 function land(reduced){
  played=true;scene.dataset.landingRun=String(++runCount);scene.classList.add('has-landed');if(reduced)return;
  const run=(el,frames,options)=>{const animation=el.animate(frames,{fill:'both',...options});animations.push(animation);animation.onfinish=()=>{if(played){animation.commitStyles();animation.cancel()}}};
  run(products,[{transform:'translate3d(0,-125%,0) rotate(-12deg)',opacity:0,offset:0},{transform:'translate3d(0,-95%,0) rotate(-8deg)',opacity:1,offset:.14},{transform:'translate3d(0,0,0) rotate(2deg) scale(1.06,.94)',offset:.43},{transform:'translate3d(0,-14%,0) rotate(-3deg) scale(.98,1.02)',offset:.62},{transform:'translate3d(0,0,0) rotate(1deg)',offset:.78},{transform:'translate3d(0,-3%,0) rotate(-1deg)',offset:.88},{transform:'translate3d(0,0,0) rotate(0)',offset:1}],{duration:1250,easing:'linear'});
  run(shadow,[{transform:'scale(.65)',opacity:.08},{transform:'scale(1.1)',opacity:.55,offset:.43},{transform:'scale(.88)',opacity:.3,offset:.62},{transform:'scale(1)',opacity:.48}],{duration:1250});
  // A single parent owns the complete drop, impact and bounce.
  const targets=[[-.18,.46],[-.09,.42],[.10,.44],[.18,.49],[.13,.53],[0,.55],[-.14,.51],[-.11,.51],[-.08,.54],[-.04,.53],[0,.55],[.04,.52],[.08,.54],[.115,.50]];
  const sceneWidth=scene.clientWidth,sceneHeight=scene.clientHeight;
  kernels.forEach((k,i)=>{
   const x=sceneWidth*targets[i][0],y=sceneHeight*targets[i][1],apex=-sceneHeight*(.14+(i%3)*.025);
   k.style.zIndex=i<3?'3':'7';
   run(k,[
    {transform:'translate3d(0,0,0) rotate(0)',opacity:0,offset:0},
    {transform:'translate3d(0,-8px,0) rotate(10deg)',opacity:1,offset:.035},
    {transform:`translate3d(${x*.48}px,${apex}px,0) rotate(${i*43+70}deg)`,opacity:1,offset:.36},
    {transform:`translate3d(${x}px,${y}px,0) rotate(${i*73+130}deg)`,opacity:1,offset:.78},
    {transform:`translate3d(${x*1.03}px,${y-12}px,0) rotate(${i*73+150}deg)`,opacity:1,offset:.88},
    {transform:`translate3d(${x*1.06}px,${y}px,0) rotate(${i*73+165}deg)`,opacity:1}
   ],{duration:1050+(i%4)*45,delay:1250*.43+(i%4)*16,easing:'linear'});
  });
 }
 scope.listen(document,'visibilitychange',()=>{animations.forEach(a=>{if(document.hidden&&a.playState==='running'){a.pause();a.pausedForVisibility=true}else if(!document.hidden&&a.pausedForVisibility){a.pausedForVisibility=false;a.play()}})});
 window.cinemaCombo={update(p,reduced,inView=true){
  lastProgress=p;lastReduced=reduced;lastInView=inView;
  const clamp=v=>Math.max(0,Math.min(1,v)),v=clamp((p-.68)/.13),reveal=assetsReady?clamp((p-.79)/.055):0,key=`${v.toFixed(4)}:${reveal.toFixed(4)}:${reduced}:${assetsReady}`;
  if(key!==last){last=key;wave.style.transform=`translate3d(0,${(1-v)*125}%,0)`;scene.style.opacity=reveal;scene.style.visibility=reveal>0?'visible':'hidden';scene.setAttribute('aria-hidden',String(reveal===0));host.style.setProperty('--combo-cover',v.toFixed(4));host.classList.toggle('combo-active',p>=.79);host.querySelector('.theater').setAttribute('aria-hidden',String(v>=.99))}
  if((!inView||p<.79)&&played)reset();if(inView&&p>=.815&&assetsReady&&!played)land(reduced);
 }};
})();

/* Three fixed panels: every pose is a pure function of scroll position. */
(()=>{
  steps.push({label:'04 / CINEMA COMBO',title:'THÊM CHÚT VỊ.<br><em>TRỌN CUỘC VUI.</em>',desc:'Bắp thơm, nước mát và một bộ phim hay. Thêm combo yêu thích để buổi hẹn ở rạp trọn vẹn hơn.',tag:'COMBO CHO BUỔI HẸN ĐIỆN ẢNH'});
  const tab=document.createElement('button');tab.dataset.step='3';tab.innerHTML='<span>04</span> Combo';tab.onclick=()=>{const el=document.querySelector('#experience');window.cinemaScrollTo(el.offsetTop+(el.offsetHeight-innerHeight)*.94)};document.querySelector('.experience-tabs').append(tab);
  const copy=document.querySelector('.experience-copy');
  const words=text=>text.split(/\s+/).map(word=>`<span class="exp-word"><span>${word}</span></span>`).join(' ');
  const panels=steps.map((s,i)=>{
    const panel=document.createElement('div');panel.className='experience-panel';
    panel.innerHTML=`<p class="eyebrow">${words(s.label)}</p><h2>${s.title.split('<br>').map(line=>`<span class="exp-line"><span>${line.startsWith('<em>')?'<em>'+words(line.replace(/<[^>]*>/g,''))+'</em>':words(line)}</span></span>`).join('')}</h2><p class="exp-description">${words(s.desc)}</p>`;
    if(i===3){const link=document.createElement('a');link.className='combo-link';link.href='#booking';link.textContent='KHÁM PHÁ COMBO ↗';panel.append(link)}
    panel.setAttribute('aria-hidden',String(i!==0));return panel;
  });
  copy.querySelector('#expLabel').remove();copy.querySelector('#expTitle').remove();copy.querySelector('#expDescription').remove();
  const stack=document.createElement('div');stack.className='experience-stack';stack.append(...panels);copy.prepend(stack);
  // Update scene state without rebuilding animated text.
  setStep=i=>{if(i===active)return;active=i;document.querySelector('#sceneTag').textContent=steps[i].tag;document.querySelector('.experience').dataset.scene=i;document.querySelectorAll('[data-step]').forEach(b=>b.classList.toggle('active',+b.dataset.step===i));panels.forEach((p,n)=>p.setAttribute('aria-hidden',String(n!==i)))};
  const clamp=v=>Math.max(0,Math.min(1,v)),ease=v=>{v=clamp(v);return v*v*(3-2*v)};
  const lines=panels.map(p=>[...p.querySelectorAll('.exp-word>span')]);
  const delays=panels.map(p=>[...p.querySelectorAll('.exp-word>span')].map(word=>{const group=word.closest('h2')||word.closest('p');const peers=[...group.querySelectorAll('.exp-word>span')],n=peers.indexOf(word)/Math.max(1,peers.length-1);return group.matches('h2')?.10+n*.34:group.classList.contains('exp-description')?.52+n*.23:n*.04}));
  const room=document.querySelector('.room'),rings=document.createElement('div');rings.className='sound-rings';rings.setAttribute('aria-hidden','true');rings.innerHTML='<i></i><i></i><i></i>';room.append(rings);
  let previous='';
  window.cinemaExperience={update(progress,entry,reduced,inView=true){
    const key=`${progress.toFixed(4)}:${entry.toFixed(4)}:${reduced}:${inView}`;if(key===previous)return;previous=key;
    panels.forEach((panel,i)=>{
      const start=i===3?.79:i/4,end=(i+1)/4;
      // Finish the old panel before revealing the next one, word by word.
      const incoming=i===0?entry:clamp((progress-start)/.135);
      const outgoing=i===3?0:clamp((progress-end+.075)/.075);
      const visible=reduced?(i===active?1:0):Math.min(incoming,1-outgoing);
      panel.style.visibility=visible>.001?'visible':'hidden';
      lines[i].forEach((word,n)=>{
        const delay=delays[i][n];
        const reveal=reduced?visible:Math.min(ease((incoming-delay)/.25),1-ease((outgoing-delay*.3)/.8));
        word.style.transform=`translate3d(0,${((1-reveal)*120).toFixed(3)}%,0)`;
      });
    });
    const sound=ease((progress-.22)/.10)*(1-ease((progress-.46)/.08));
    window.cinemaCombo?.update(progress,reduced,inView);
    rings.style.opacity=reduced?'0':sound.toFixed(3);
    [...rings.children].forEach((ring,i)=>ring.style.transform=`scale(${(.72+progress*.6+i*.18).toFixed(3)})`);
  }};
})();

/* One room, three camera compositions, driven by the shared site clock. */
(()=>{
 const theater=document.querySelector('.theater'),room=theater.querySelector('.room'),seats=room.querySelector('.seats');
 const clamp=v=>Math.max(0,Math.min(1,v)),ease=v=>{v=clamp(v);return v*v*(3-2*v)},mix=(a,b,t)=>a+(b-a)*t;
 seats.innerHTML=Array.from({length:4},(_,r)=>`<div class="seat-row" style="--row:${r}">${Array.from({length:7},(_,c)=>c===3?'<div class="seat-aisle" aria-hidden="true"></div>':`<button class="seat" type="button" tabindex="-1" data-seat="${r*7+c}" data-row="${r}" aria-label="Ghế ${String.fromCharCode(65+r)}${c<3?c+1:c}, ${r>1?'VIP':'thường'} · Minh họa" aria-pressed="false"><span class="seat-back"></span><span class="seat-cushion"></span><span class="seat-arm arm-left"></span><span class="seat-arm arm-right"></span><span class="seat-number">${String.fromCharCode(65+r)}${c<3?c+1:c}</span></button>`).join('')}</div>`).join('');
 const speakers=document.createElement('div');speakers.className='speaker-system';speakers.setAttribute('aria-hidden','true');speakers.innerHTML=['left','right'].map(side=>`<div class="speaker speaker-${side}"><i class="speaker-tweeter"></i><i class="speaker-driver"></i><i class="speaker-driver lower"></i><span>CINEMA SOUND</span><div class="speaker-waves"><b></b><b></b><b></b></div></div>`).join('');room.append(speakers);
 const rails=document.createElement('div');rails.className='room-rails';rails.setAttribute('aria-hidden','true');rails.innerHTML='<i></i><i></i>';room.append(rails);
 const dust=document.createElement('div');dust.className='projector-dust';dust.setAttribute('aria-hidden','true');dust.innerHTML=Array.from({length:10},(_,i)=>`<i style="left:${23+i*5.3}%;top:${30+(i*17%49)}%"></i>`).join('');room.append(dust);
 const walls=document.createElement('div');walls.className='room-walls';walls.setAttribute('aria-hidden','true');walls.innerHTML='<div class="room-wall wall-left"><i></i><i></i><i></i></div><div class="room-wall wall-right"><i></i><i></i><i></i></div>';room.append(walls);
 const equalizer=document.createElement('div');equalizer.className='iso-equalizer';equalizer.setAttribute('aria-hidden','true');equalizer.innerHTML=Array.from({length:13},(_,i)=>`<div class="iso-bar" style="--tone:${i%3}"><i class="bar-front"></i><i class="bar-side"></i><i class="bar-top"></i></div>`).join('');room.append(equalizer);
 const bars=[...equalizer.children],wallFaces=[...walls.children],screen=room.querySelector('.screen'),speakerBoxes=[...speakers.querySelectorAll('.speaker')];
 const defaultSpot=seats.querySelector('[data-seat="15"]');defaultSpot.classList.add('is-spotlit');
 const preview=document.createElement('div');preview.className='seat-preview';preview.setAttribute('aria-live','polite');preview.setAttribute('aria-hidden','true');preview.innerHTML='<small>Minh họa</small><strong>Chọn một ghế</strong><span>Rê chuột hoặc chạm ghế để xem thử.</span>';theater.append(preview);
 const note=theater.querySelector('.orbit-label');note.textContent='RÊ CHUỘT ĐỂ KHÁM PHÁ CHIỀU SÂU';
 const buttons=[...seats.querySelectorAll('button')],rows=[...seats.querySelectorAll('.seat-row')],waves=[...room.querySelectorAll('.speaker-waves b')],motes=[...dust.children];
 let seatEnabled=null,selected=null,phase=-1,p=0,visible=false,reduced=false,exit=0,px=0,py=0,tx=0,ty=0,bounds=null,last='',lastCamera='',lastAmbient=-1,lastFrame=null,motionTime=0,clickAge=99,bodyLift=0,seatAnimation=null;
 const barLevels=bars.map(()=>.45),driverLevels=[1,1];
 function describe(button,chosen=false){const vip=+button.dataset.row>1,name=button.querySelector('.seat-number').textContent;preview.querySelector('strong').textContent=`Ghế ${name} · ${vip?'VIP':'Thường'}`;preview.querySelector('span').textContent=chosen?'Chỉ xem thử, chưa đặt ghế.':'Bấm ghế để xem thử.'}
 buttons.forEach(button=>{button.addEventListener('pointerenter',()=>{if(phase===2)describe(button,button===selected)});button.addEventListener('focus',()=>{if(phase===2)describe(button,button===selected)});button.addEventListener('click',()=>{if(phase!==2)return;seatAnimation?.cancel();buttons.forEach(b=>b.style.removeProperty('transform'));selected=button;buttons.forEach(b=>{b.classList.toggle('is-spotlit',b===button);b.classList.toggle('is-picked',b===button);b.setAttribute('aria-pressed',String(b===button))});describe(button,true);if(!reduced){seatAnimation=button.animate([{transform:'translate3d(0,-12px,38px) scale(1)'},{transform:'translate3d(0,-30px,85px) scale(1.75)',offset:.48},{transform:'translate3d(0,-18px,55px) scale(1.3)'}],{duration:680,easing:'cubic-bezier(.2,.75,.25,1)',fill:'both'});const animation=seatAnimation;animation.onfinish=()=>{if(selected===button&&phase===2){animation.commitStyles();animation.cancel()}}}else button.style.transform='translate3d(0,-18px,55px) scale(1.3)'})});
 seats.addEventListener('pointerleave',()=>{if(selected)describe(selected,true)});
 // Replace legacy drag handlers; hover never starts a separate render loop.
 theater.onpointerdown=null;theater.onpointerup=null;theater.onpointercancel=null;
 theater.onpointerenter=()=>{bounds=theater.getBoundingClientRect()};
 theater.onpointermove=e=>{if(!bounds||e.pointerType==='touch')return;tx=clamp((e.clientX-bounds.left)/bounds.width)*2-1;ty=clamp((e.clientY-bounds.top)/bounds.height)*2-1};
 theater.onpointerleave=()=>{tx=0;ty=0;bounds=null};scope.listen(window,'resize',()=>{bounds=null},{passive:true});
 function ripple(event){if(phase!==0||p>=.25)return;clickAge=0;if(reduced)return;const r=theater.getBoundingClientRect(),x=typeof event?.clientX==='number'?event.clientX-r.left:r.width/2,y=typeof event?.clientY==='number'?event.clientY-r.top:r.height/2;
  for(let i=0;i<2;i++){const ring=document.createElement('span');ring.className='room-click-ripple';ring.style.left=x+'px';ring.style.top=y+'px';ring.setAttribute('aria-hidden','true');theater.append(ring);const a=ring.animate([{transform:'translate(-50%,-50%) scale(.12)',opacity:.7},{transform:'translate(-50%,-50%) scale(2.5)',opacity:0}],{duration:850,delay:i*110,easing:'cubic-bezier(.16,.65,.3,1)',fill:'both'});a.onfinish=()=>ring.remove()}}
 theater.addEventListener('click',ripple);theater.addEventListener('keydown',e=>{if(phase===0&&(e.key==='Enter'||e.key===' ')){e.preventDefault();ripple()}});
 const poses=[{x:21,y:-24,s:.91,dy:7},{x:25,y:-25,s:.94,dy:5},{x:9,y:-13,s:1.10,dy:-24}];
 window.cinemaTheater={update(progress,entry,leaving,reduce,inView){p=progress;exit=leaving;reduced=reduce;visible=inView;
  const interactive=progress>=.5&&progress<.75;if(interactive!==seatEnabled){seatEnabled=interactive;buttons.forEach(b=>{b.disabled=!interactive;b.tabIndex=interactive?0:-1});preview.setAttribute('aria-hidden',String(!interactive))}
  const next=Math.min(2,Math.floor(progress*4));if(next!==phase){phase=next;if(phase!==2){seatAnimation?.cancel();buttons.forEach(b=>b.style.removeProperty('transform'))}theater.tabIndex=phase===0?0:-1;if(phase===0){theater.setAttribute('role','button');theater.setAttribute('aria-label','Chạm để tạo gợn sáng trên mô hình rạp')}else{theater.removeAttribute('role');theater.removeAttribute('aria-label')}note.textContent=phase===0?'BẤM ĐỂ CHẠM VÀO KHÔNG GIAN':phase===1?'ÂM THANH BAO QUANH · MÔ PHỎNG':'RÊ HOẶC BẤM GHẾ ĐỂ KHÁM PHÁ';theater.dataset.view=['space','sound','seats'][phase]}
 },tick(time){const dt=lastFrame===null?0:Math.min(.04,Math.max(0,(time-lastFrame)/1000));lastFrame=time;if(!visible||document.hidden)return;
  const follow=1-Math.exp(-dt*8);
  px=reduced?0:mix(px,tx,follow);py=reduced?0:mix(py,ty,follow);
  const a=ease((p-.20)/.15),b=ease((p-.45)/.15),pose={};for(const key of ['x','y','s','dy'])pose[key]=mix(mix(poses[0][key],poses[1][key],a),poses[2][key],b);
  const audio=a*(1-b),near=b,parallax=1-near*.65;
  if(!reduced&&audio>.01)motionTime+=dt;
  const bodyTarget=reduced?0:(.5+.5*Math.sin(motionTime*Math.PI*2*1.4))**2;
  bodyLift=mix(bodyLift,bodyTarget,1-Math.exp(-dt*14));if(clickAge<2)clickAge+=dt;
  const spring=reduced?0:Math.sin(clickAge*18)*Math.exp(-clickAge*5),hop=reduced?0:audio*bodyLift*13;
  const key=[pose.x,pose.y,pose.s,pose.dy,px,py,exit].map(n=>n.toFixed(3)).join(':');
  const cameraKey=key+':'+hop.toFixed(3)+':'+spring.toFixed(3);
  if(cameraKey!==lastCamera){lastCamera=cameraKey;room.style.transform=`translate3d(0,${(pose.dy-exit*20-hop-spring*7).toFixed(2)}px,0) rotateX(${(pose.x-py*2*parallax).toFixed(2)}deg) rotateY(${(pose.y+px*4*parallax).toFixed(2)}deg) scale(${(pose.s-exit*.14+spring*.028).toFixed(3)})`}
  if(key!==last){last=key;rows.forEach((row,i)=>{row.style.transform=`translate3d(${(px*(i+1)*1.5*parallax).toFixed(2)}px,${(py*(i+1)*.8*parallax+audio*(i-1.5)*17+near*(i-1.5)*22).toFixed(2)}px,${(i*21+near*i*35).toFixed(2)}px)`;row.style.opacity=(1-audio*.52).toFixed(3)});
   wallFaces.forEach((wall,i)=>wall.style.transform=`translateX(${(i===0?-1:1)*audio*30}px) rotateY(${(i===0?1:-1)*(54-audio*122+near*22)}deg)`);
   walls.style.opacity=(1-audio*.7-near*.8).toFixed(3);
   screen.style.transform=`translate3d(0,${(-audio*28-near*18).toFixed(2)}px,${(-65-audio*45-near*30).toFixed(2)}px) scale(${(1-audio*.18-near*.12).toFixed(3)})`;
   speakerBoxes.forEach((box,i)=>box.style.transform=`translate3d(${(i===0?-1:1)*audio*22}px,${-audio*15}px,${-25+audio*85}px)`);
   equalizer.style.opacity=audio.toFixed(3);if(reduced)bars.forEach((bar,i)=>bar.style.transform=`scaleY(${.3+(i*7%9)/13})`);equalizer.style.visibility=audio>.01?'visible':'hidden';equalizer.style.transform=`translate3d(0,${(1-audio)*60}px,95px) scale(${.7+audio*.3})`;
   theater.style.setProperty('--sound-focus',audio.toFixed(3));theater.style.setProperty('--seat-focus',near.toFixed(3))}
  if(reduced)return;
  // Full-rate smooth rhythm; the local clock pauses when the scene is inactive.
  if(audio>.01){
   const beat=motionTime*Math.PI*2*1.4;
   bars.forEach((bar,i)=>{
    const pulse=(.5+.5*Math.sin(beat-i*.32))**2;
    const phrase=.5+.5*Math.sin(motionTime*1.3+i*.55);
    const target=.18+pulse*.72+phrase*.13;
    const follow=1-Math.exp(-dt/(target > barLevels[i] ? .07 : .15));
    barLevels[i]=mix(barLevels[i],target,follow);
    bar.style.transform=`scaleY(${barLevels[i].toFixed(4)})`;
   });
   speakerBoxes.forEach((box,i)=>{const target=1+(.5+.5*Math.sin(beat-i*.15))**2*.09;driverLevels[i]=mix(driverLevels[i],target,1-Math.exp(-dt*18));box.style.setProperty('--driver-beat',driverLevels[i].toFixed(4))});
   waves.forEach((w,i)=>{const q=(motionTime/3.4+(i%3)/3)%1;w.style.transform=`translate3d(0,0,35px) scale(${(.45+q*1.35).toFixed(4)})`;w.style.opacity=(Math.sin(Math.PI*q)**2*audio*.6).toFixed(4)});
  }
  // Dust remains sparse and inexpensive; it does not throttle the audio animation.
  if(time-lastAmbient<50)return;lastAmbient=time;
  if(phase===0)motes.forEach((m,i)=>{m.style.transform=`translate3d(${Math.sin(time/3000+i)*6}px,${-((time/160+i*13)%45)}px,0)`;m.style.opacity=(.15+Math.sin(time/1400+i)**2*.45).toFixed(2)});
 }};
})();

/* Curved marquee: fixed geometry, transforms only, one shared site clock. */
(()=>{
 const curtain=document.createElement('div');curtain.className='finale-curtain';curtain.setAttribute('aria-hidden','true');document.querySelector('.experience').append(curtain);
 const section=document.querySelector('#booking'),stage=section.querySelector('.booking-wall'),reduce=matchMedia('(prefers-reduced-motion: reduce)');
 const films=[{title:'DUNE: PART TWO',src:'dune.webp'},{title:'AVATAR: THE WAY OF WATER',src:'avatar.webp'},{title:'TOP GUN: MAVERICK',src:'maverick.webp'},{title:'INTERSTELLAR',src:'interstellar.webp'},{title:'INCEPTION',src:'inception.webp'},{title:'AVENGERS: ENDGAME',src:'endgame.webp'},{title:'DUNE: PART TWO',src:'dune-flight.webp'}];
 const lanes=Array.from({length:3},(_,row)=>{const lane=document.createElement('div');lane.className='wall-lane';lane.setAttribute('aria-hidden','true');lane.innerHTML=Array.from({length:8},(_,i)=>{const f=films[(i+row*2)%films.length];return `<div class="wall-film"><img src="/homepage/assets/booking-wall/${f.src}" alt="" loading="eager" fetchpriority="low" decoding="async" width="640" height="360"><span>${f.title}</span></div>`}).join('');stage.append(lane);return [...lane.children]});
 const textNodes=[...section.querySelectorAll('.booking-center .eyebrow,.booking-center h2,.booking-meta>span')];
 textNodes.forEach(node=>{node.innerHTML=node.innerHTML.split(/(<br\s*\/?>)/i).map(part=>/^<br/i.test(part)?part:part.trim().split(/\s+/).map(word=>`<span class="exp-word"><span>${word}</span></span>`).join(' ')).join('')});
 const words=[...section.querySelectorAll('.booking-center .exp-word>span')];let reveal=0,lastText=-1;const button=section.querySelector('.booking-cta');
 const toggle=section.querySelector('.wall-motion');let paused=false,dialogOpen=false,visible=false,lastTime=null,offset=0,width=0,card=0,step=0,height=0,needsMeasure=true,dirty=true;
 const measure=()=>{width=stage.clientWidth;height=stage.clientHeight;card=Math.max(205,Math.min(350,innerWidth*.22));step=card+18;lanes.flat().forEach(el=>el.style.width=card+'px');needsMeasure=false;dirty=true};
 scope.ResizeObserver(()=>needsMeasure=true).observe(stage);scope.IntersectionObserver(([e])=>{visible=e.isIntersecting;lastTime=null;dirty=true},{rootMargin:'120px'}).observe(section);
 toggle.onclick=()=>{paused=!paused;toggle.setAttribute('aria-pressed',String(paused));toggle.setAttribute('aria-label',paused?'Tiếp tục chuyển động ảnh phim':'Tạm dừng chuyển động ảnh phim');toggle.textContent=paused?'▶':'Ⅱ';dirty=true};scope.listen(reduce,'change',()=>{lastText=-1;dirty=true});const dialogs=[...document.querySelectorAll('dialog')];const dialogObserver=scope.MutationObserver(()=>{dialogOpen=dialogs.some(d=>d.open);lastTime=null});dialogs.forEach(d=>dialogObserver.observe(d,{attributes:true,attributeFilter:['open']}));
 window.cinemaBookingWall={setTransition(value){curtain.style.transform=`translate3d(0,${((1-value)*100).toFixed(3)}%,0)`},setScroll(value){if(Math.abs(value-reveal)>.0001){reveal=value;dirty=true}},tick(time){if(!visible||document.hidden||scope.blocked){lastTime=null;return}if(needsMeasure)measure();const dt=lastTime===null?0:Math.min(.05,(time-lastTime)/1000);lastTime=time;const moving=!paused&&!dialogOpen&&!reduce.matches;if(moving){offset=(offset+dt*22)%(step*8);dirty=true}if(!dirty)return;dirty=false;
  if(reveal!==lastText){lastText=reveal;words.forEach((word,i)=>{const start=i/Math.max(1,words.length-1)*.58,t=reduce.matches?1:Math.max(0,Math.min(1,(reveal-start)/.38)),v=t*t*(3-2*t);word.style.transform=`translate3d(0,${((1-v)*120).toFixed(3)}%,0)`});
  const v=reduce.matches?1:Math.max(0,Math.min(1,(reveal-.35)/.45));button.style.opacity=v.toFixed(3);button.style.setProperty('--cta-entry',`${((1-v)*18).toFixed(2)}px`);}
  lanes.forEach((cards,row)=>cards.forEach((el,i)=>{const ring=step*8,shift=(row===1?-offset:offset)+row*step*.58,x=((i*step-shift+ring*3)%ring)-ring/2,n=Math.max(-1.5,Math.min(1.5,x/(width*.53))),z=105-n*n*160,y=height*.5+(row-1)*(card*.5625+24)-card*.28125+n*n*15;
   el.style.transform=`translate3d(${(width/2+x-card/2).toFixed(2)}px,${y.toFixed(2)}px,${z.toFixed(2)}px) rotateY(${(-n*24).toFixed(2)}deg) rotateZ(${(n*1.8).toFixed(2)}deg)`;
  }));
 }};
})();

/* Lenis supplies the scroll position; a single clock drives the complete scene. */
(()=>{
  'use strict';
  const root=document.documentElement,film=document.querySelector('#films'),track=document.querySelector('#posterTrack'),experience=document.querySelector('#experience'),booking=document.querySelector('#booking'),lights=[...document.querySelectorAll('.atmosphere-light')];
  const reduce=matchMedia('(prefers-reduced-motion: reduce)'),mobile=matchMedia('(max-width:760px)');
  const clamp=(v,a=0,b=1)=>Math.max(a,Math.min(b,v)),smooth=v=>{v=clamp(v);return v*v*(3-2*v)},mix=(a,b,p)=>a.map((n,i)=>Math.round(n+(b[i]-n)*p));
  const hero=document.querySelector('.hero'),heroWrap=document.querySelector('.hero-scroll'),progress=document.querySelector('.journey-progress'),tabs=[...document.querySelectorAll('[data-step]')];
  const lightLayer=document.querySelector('.journey-light'),darkLayer=document.querySelector('.journey-dark'),warmLayer=document.querySelector('.journey-warm');
  const written=new WeakMap();
  function prop(el,key,value){value=String(value);let cache=written.get(el);if(!cache){cache={};written.set(el,cache)}if(cache[key]!==value){el.style.setProperty(key,value);cache[key]=value}}
  function transform(el,value){prop(el,'transform',value)}
  let lenis=null,geometry={},dirty=true,lastY=-1,frameId=0,measurePending=true,reducedStep=0;
  tabs.forEach(tab=>{const scrollToStep=tab.onclick;tab.onclick=event=>{if(!reduce.matches){scrollToStep?.call(tab,event);return}reducedStep=+tab.dataset.step;dirty=true}});
  function initLenis(){if(!reduce.matches&&window.Lenis){lenis=scope.lenis({lerp:.095,smoothWheel:true,syncTouch:false,anchors:false,prevent:node=>!!node.closest?.('dialog')});root.dataset.scrollEngine='lenis'}else root.dataset.scrollEngine='native'}
  initLenis();window.cinemaMotionReady=true;
  window.cinemaScrollTo=(target,options={})=>{if(lenis)lenis.scrollTo(target,{duration:1.15,...options});else window.scrollTo({top:typeof target==='number'?target:target.getBoundingClientRect().top+scrollY,behavior:reduce.matches?'instant':'smooth'})};
  function measure(){measurePending=false;const vh=innerHeight;geometry={vh,filmTop:film.offsetTop,filmRange:Math.max(1,film.offsetHeight-vh),expTop:experience.offsetTop,expRange:Math.max(1,experience.offsetHeight-vh),bookingTop:booking.parentElement.offsetTop,maxScroll:Math.max(1,root.scrollHeight-vh)};dirty=true;lenis?.resize()}
  const queueMeasure=()=>{measurePending=true;dirty=true};
  scope.listen(window,'resize',queueMeasure,{passive:true});scope.listen(window,'scroll',()=>dirty=true,{passive:true});scope.listen(mobile,'change',queueMeasure);
  document.fonts?.ready.then(queueMeasure);scope.listen(window,'load',queueMeasure,{once:true});scope.MutationObserver(queueMeasure).observe(track,{childList:true});
  function draw(y){
    const g=geometry,vh=g.vh,reduceMotion=reduce.matches;
    const light=smooth((y-(g.filmTop-vh*.82))/(vh*.72)),dark=smooth((y-(g.expTop-vh*.88))/(vh*.8));
    let bg=mix([16,16,15],[241,239,231],light);bg=mix(bg,[18,18,17],dark);
    const bookingIn=smooth((y-(g.bookingTop-vh*.8))/(vh*.9));bg=mix(bg,[24,17,14],bookingIn*.7);
    // Crossfade pre-rendered layers instead of repainting a full-screen gradient per frame.
    prop(lightLayer,'opacity',light.toFixed(3));prop(darkLayer,'opacity',dark.toFixed(3));prop(warmLayer,'opacity',(bookingIn*.7).toFixed(3));
    const ink=bg[0]>145?'25,24,22':'241,239,231';prop(film,'--journey-ink',ink);prop(film,'--gallery-edge',`rgb(${bg.join(',')})`);
    transform(progress,`scaleX(${clamp(y/g.maxScroll).toFixed(4)})`);
    const hp=reduceMotion?0:clamp(y/(vh*(mobile.matches ? .35 : .65)));prop(heroWrap,'--hero-progress',hp.toFixed(4));
    const fp=clamp((y-g.filmTop)/g.filmRange);prop(film,'--film-progress',fp.toFixed(4));
    window.cinemaGallery?.setScroll(fp);
    const ep=reduceMotion?(reducedStep+.5)/4:clamp((y-g.expTop)/g.expRange),entry=reduceMotion?1:smooth((y-(g.expTop-vh*.75))/(vh*.75)),exit=reduceMotion?0:smooth((y-(g.bookingTop-vh*.9))/(vh*.9));
    if(typeof setStep==='function')setStep(Math.floor(Math.min(.999,ep)*4));
    window.cinemaExperience?.update(ep,entry,reduceMotion,y>g.expTop-vh*.25&&y<g.bookingTop-vh*.6);
    const theaterVisible=y>g.expTop-vh&&y<g.bookingTop+vh*.15;
    window.cinemaTheater?.update(ep,entry,exit,reduceMotion,theaterVisible);
    const bookingVisible=y>g.bookingTop-vh*1.2;
    if(!reduceMotion&&theaterVisible){
      experience.style.setProperty('--theater-y',`${(1-entry)*70-exit*60}px`);experience.style.setProperty('--theater-scale',`${.86+entry*.14-exit*.12}`);
      experience.style.setProperty('--experience-copy-y',`${(1-entry)*45-exit*45}px`);experience.style.setProperty('--experience-copy-opacity',`${Math.min(1,entry*1.5)*(1-exit*.5)}`);
    }
    if(!reduceMotion&&bookingVisible){
      booking.style.setProperty('--booking-title-y',`${(1-bookingIn)*65}px`);booking.style.setProperty('--booking-title-rotate',`${(1-bookingIn)*14}deg`);booking.style.setProperty('--booking-opacity',`${.25+bookingIn*.75}`);booking.style.setProperty('--booking-button-y',`${(1-bookingIn)*40}px`);
    }
    window.cinemaBookingWall?.setTransition(smooth((y-(g.bookingTop-vh*1.15))/(vh*.9)));
    window.cinemaBookingWall?.setScroll(bookingIn);
    prop(booking,'--booking-light',(.3+bookingIn*.7).toFixed(3));
    tabs.forEach((tab,i)=>prop(tab,'--tab-progress',clamp(ep*4-i).toFixed(3)));
    prop(lights[0],'opacity',((.04+dark*.12+bookingIn*.12)*(1-light*(1-dark)*.9)).toFixed(3));prop(lights[1],'opacity',(.03+dark*.08).toFixed(3));
    if(!reduceMotion&&theaterVisible){lights[0].style.transform=`translate3d(${(ep-.5)*20}%,${exit*-12}%,0)`;lights[1].style.transform=`translate3d(${(1-ep)*-12}%,${ep*15}%,0)`}
  }
  window.cinemaMoveFilms=dir=>window.cinemaGallery?.move(dir);
  track.addEventListener('focusin',e=>{const card=e.target.closest('.poster');if(card?.matches(':focus-visible'))window.cinemaGallery?.focusCard(card)});
  scope.listen(document,'click',e=>{const a=e.target.closest('a[href^="#"]');if(!a)return;const hash=a.getAttribute('href'),target=hash==='#'?0:document.getElementById(hash.slice(1));if(target===null)return;e.preventDefault();const top=target===0?0:target.getBoundingClientRect().top+scrollY-85;window.cinemaScrollTo(Math.max(0,top));/* Router retains ownership of history. */});
  const dialogs=[...document.querySelectorAll('dialog')];function syncDialogs(){const open=dialogs.some(d=>d.open);document.body.classList.toggle('modal-open',open);if(open)lenis?.stop();else lenis?.start();dirty=true}const dialogObserver=scope.MutationObserver(syncDialogs);dialogs.forEach(d=>dialogObserver.observe(d,{attributes:true,attributeFilter:['open']}));
  // Stop the trailer off screen, without resuming a video the visitor paused.
  scope.IntersectionObserver(entries=>{for(const e of entries){hero.classList.toggle('motion-visible',e.isIntersecting);window.cinemaHero.setVisible(e.isIntersecting)}},{threshold:0}).observe(document.querySelector('.hero'));
  scope.IntersectionObserver(entries=>entries.forEach(e=>e.target.classList.toggle('motion-visible',e.isIntersecting)),{rootMargin:'100px'}).observe(experience.querySelector('.experience'));
  scope.listen(reduce,'change',()=>{lenis?.destroy();lenis=null;initLenis();queueMeasure();if(reduce.matches)window.cinemaHero.pause()});
  function tick(time){
    // Read geometry first, write styles afterwards, and share one clock with the banner.
    if(document.hidden||scope.blocked){frameId=scope.frame(tick);return}if(measurePending)measure();
    lenis?.raf(time);const y=scrollY;
    window.cinemaHeaderTick?.();
    if(dirty||Math.abs(y-lastY)>.05){draw(y);lastY=y;dirty=false}
    window.cinemaBookingWall?.tick(time);window.cinemaTheater?.tick(time);window.cinemaHero?.tick(time);window.cinemaGallery?.tick(time);
    frameId=scope.frame(tick)
  }
  measure();draw(scrollY);frameId=scope.frame(tick);
  scope.listen(window,'pagehide',()=>{scope.cancelFrame(frameId);lenis?.destroy()},{once:true});
})();

} catch(error) {scope.dispose();throw error}
return ()=>scope.dispose();
}
