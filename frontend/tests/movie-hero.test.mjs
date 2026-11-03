import {mkdir} from 'node:fs/promises'
import { testEnvironment } from './testEnvironment.mjs'
import {test,before,after} from 'node:test'
import assert from 'node:assert/strict'
import {spawn} from 'node:child_process'
import {setTimeout as delay} from 'node:timers/promises'
import {chromium} from 'playwright'
const base='http://127.0.0.1:4247';let server,browser
before(async()=>{server=spawn(process.execPath,['--preserve-symlinks','scripts/vite.mjs','dev','--host','127.0.0.1','--port','4247','--strictPort'],{stdio:'ignore',env:{...process.env,...testEnvironment,VITE_CINEMA_AUTH_SOURCE:'api',VITE_CINEMA_ADMIN_MOVIE_SOURCE:'api',VITE_CINEMA_CATALOGUE_SOURCE:'api',VITE_CINEMA_ADMIN_DATA_SOURCE:'mock',VITE_API_BASE_URL:base,CINEMA_VITE_CACHE_DIR:'node_modules/.tmp/movies-api-4247'}});for(let i=0;i<150;i++){try{if((await fetch(base)).ok)break}catch{/* starting */}await delay(100)}browser=await chromium.launch({headless:true})})
after(async()=>{await browser?.close();server?.kill()})
const movie={id:'9007199254740993',title:'Phim thật API',description:'Nội dung thật',director:'Đạo diễn Việt',durationMinutes:120,releaseDate:'2099-12-31',ageRating:'T13',country:'Việt Nam',language:null,genres:[{id:'25',name:'Hành động'}],posterUrl:null,backdropUrl:'/hero-test.svg',trailerVideoId:'dQw4w9WgXcQ',publication:'DRAFT',status:'soon',version:'0',hasShowtime:false}
async function setup(admin=true){const context=await browser.newContext({reducedMotion:'reduce'}),page=await context.newPage(),calls=[],errors=[];page.on('pageerror',e=>errors.push(e.message));let active=admin,failure=false,conflict=false,lost=false;
 await context.route('https://**',r=>r.abort());await context.route(base+'/api/**',async route=>{const req=route.request(),u=new URL(req.url()),p=u.pathname;calls.push({path:p,method:req.method(),query:Object.fromEntries(u.searchParams),csrf:req.headers()['x-xsrf-token']});if(p==='/api/auth/csrf')return route.fulfill({json:{token:'test-csrf',headerName:'X-XSRF-TOKEN'}});if(p==='/api/auth/refresh')return route.fulfill(active?{json:{accessToken:'test-memory',expiresAt:new Date(Date.now()+900000).toISOString(),sessionFamily:'test-family',user:{accountId:'1',role:'ADMIN',fullName:'Admin Test'}}}:{status:401,json:{}});if(p==='/api/auth/logout'){active=false;return route.fulfill({status:204})}if(p.endsWith('/genres'))return route.fulfill({json:movie.genres});if(p==='/api/admin/movies'||p==='/api/movies'){if(failure)return route.fulfill({status:503,json:{message:'Catalogue unavailable'}});const items=u.searchParams.get('keyword')==='empty'?[]:[{...movie,posterUrl:admin?null:'/api/movie-assets/test',publication:admin?'DRAFT':'PUBLISHED'}];return route.fulfill({json:{items,total:items.length,page:0,size:20}})}if(p.endsWith('/'+movie.id)){if(req.method()==='PATCH'){if(conflict)return route.fulfill({status:409,json:{message:'Phim đã thay đổi.'}});if(lost)return route.abort();assert.equal(req.headers()['x-xsrf-token'],'test-csrf')}if(failure)return route.fulfill({status:404,json:{message:'Không tìm thấy phim.'}});return route.fulfill({json:{...movie,posterUrl:admin?null:'/api/movie-assets/test',publication:admin?'DRAFT':'PUBLISHED'}})}return route.fulfill({status:404,json:{}})});
 return {context,page,calls,errors,fail:v=>{failure=v},conflict:v=>{conflict=v},lost:v=>{lost=v}}
}

test('detail hero backdrop, portrait ratio, long content and image fallbacks on desktop/mobile',async()=>{
 const s=await setup(false);const dir='C:/Users/Lenovo/OneDrive/Tài liệu/ChatGPT/Cinema/movie-detail-hero-20261031';await mkdir(dir,{recursive:true});
 try {
 await s.context.route(base+'/hero-test.svg',r=>r.fulfill({contentType:'image/svg+xml',body:'<svg xmlns="http://www.w3.org/2000/svg" width="1600" height="900"><rect width="1600" height="900" fill="#45657c"/><circle cx="1100" cy="300" r="300" fill="#b36f4b"/></svg>'}));
 await s.context.route(base+'/api/movie-assets/test',r=>r.fulfill({contentType:'image/svg+xml',body:'<svg xmlns="http://www.w3.org/2000/svg" width="400" height="600"><rect width="400" height="600" fill="#375d73"/></svg>'}));
 for(const mobile of [false,true])for(const mode of ['normal','long','missing','broken']){
 movie.title=mode==='long'?'Tên phim dài '.repeat(12):'Phim thật API';movie.description=mode==='long'?'Mô tả dài để kiểm tra bố cục. '.repeat(100):'Nội dung thật';movie.backdropUrl=mode==='missing'?null:mode==='broken'?'/broken-hero.svg':'/hero-test.svg';
 await s.page.setViewportSize(mobile?{width:390,height:844}:{width:1440,height:1000});await s.page.goto(base+'/movies/'+movie.id);await s.page.locator('.movie-copy h1').waitFor();
 if(mode==='broken')await s.page.waitForFunction(()=>!document.querySelector('.movie-hero-backdrop'));
 const bounds=await s.page.evaluate(()=>{const hero=document.querySelector('.movie-hero'),poster=hero.querySelector('.movie-poster img'),copy=hero.querySelector('.movie-copy');return {overflow:document.documentElement.scrollWidth>innerWidth+1,ratio:poster.getBoundingClientRect().width/poster.getBoundingClientRect().height,top:Math.abs(poster.getBoundingClientRect().top-copy.getBoundingClientRect().top),inline:!!copy.querySelector('img'),background:!!hero.querySelector('.movie-hero-backdrop')}});
 assert.equal(bounds.overflow,false);assert.ok(Math.abs(bounds.ratio-2/3)<.02);if(!mobile)assert.ok(bounds.top<2);assert.equal(bounds.inline,false);assert.equal(bounds.background,!['missing','broken'].includes(mode));
 if(mode==='normal'){await s.page.getByRole('button',{name:'Xem trailer',exact:true}).click();await s.page.locator('iframe').waitFor();await s.page.keyboard.press('Escape');assert.equal(await s.page.locator('iframe').count(),0);await s.page.getByRole('link',{name:'Xem lịch chiếu',exact:true}).click();await s.page.locator('#showtimes').waitFor();}
 await s.page.screenshot({path:dir+'/'+(mobile?'mobile':'desktop')+'-'+mode+'.png',fullPage:true});
 }
 await s.page.route(base+'/api/movie-assets/test',r=>r.abort());await s.page.goto(base+'/movies/'+movie.id);await s.page.locator('.movie-poster [role=img]').waitFor();await s.page.screenshot({path:dir+'/mobile-poster-error.png',fullPage:true});
 assert.deepEqual(s.errors,[]);
 }finally{await s.context.close()}
})
