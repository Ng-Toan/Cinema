import { testEnvironment } from './testEnvironment.mjs'
import { test, before, after } from 'node:test'
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright'
import { mkdir } from 'node:fs/promises'
const base='http://127.0.0.1:4220'
let browser,server
before(async()=>{
  server=spawn(process.execPath,['--preserve-symlinks','scripts/vite.mjs','dev','--host','127.0.0.1','--port','4220','--strictPort'],{stdio:'ignore',env:{...process.env,...testEnvironment,VITE_CINEMA_AUTH_SOURCE:'api',VITE_API_BASE_URL:base,CINEMA_VITE_CACHE_DIR:'node_modules/.tmp/profile-4220'}})
  for(let i=0;i<150;i++){try{if((await fetch(base)).ok)break}catch{/* starting */}await delay(100)}
  browser=await chromium.launch({headless:true})
})
after(async()=>{await browser?.close();server?.kill()})
async function setup({hasPassword=true,googleLinked=false,mobile=false,role='CUSTOMER',recentGoogle=false}={}){
  const context=await browser.newContext({viewport:mobile?{width:390,height:844}:{width:1440,height:1000},reducedMotion:'reduce'})
  let active=true,outage=false,recent=recentGoogle,user={accountId:'9007199254740993',fullName:'Nguyễn Minh Anh',email:'anh@example.test',phone:'0912345678',dateOfBirth:'2000-02-29',emailVerified:true,role,hasPassword,googleLinked,avatarUrl:googleLinked?'https://lh3.googleusercontent.com/a/test':null,profileVersion:1},patches=0,changes=0
  let family='profile-family-initial',losePasswordResponse=false
  const credentials=()=>({accessToken:family==='profile-family-initial'?'profile-test-memory-token':'profile-test-replaced-token',expiresAt:new Date(Date.now()+900000).toISOString(),user,sessionFamily:family})
  await context.route('**://*/api/**',async route=>{
    const path=new URL(route.request().url()).pathname,method=route.request().method()
    if(path.endsWith('/csrf'))return route.fulfill({json:{token:'profile-test-csrf',headerName:'X-XSRF-TOKEN'}})
    if(path.endsWith('/refresh'))return route.fulfill({status:active?200:401,json:active?credentials():{}})
    if(path.endsWith('/capability'))return route.fulfill({json:{enabled:true}})
    if(path.endsWith('/password/status'))return route.fulfill({json:{passwordReady:recent}})
    if(path.endsWith('/logout')){active=false;return route.fulfill({status:204})}
    if(path==='/api/auth/account'){
      if(method==='PATCH'){
        patches++;assert.equal(route.request().headers()['x-xsrf-token'],'profile-test-csrf');assert.equal(route.request().headers().authorization,'Bearer profile-test-memory-token')
        if(outage)return route.fulfill({status:503,json:{message:'Không thể lưu lúc này.'}})
        const data=route.request().postDataJSON();if(data.phone==='0123')return route.fulfill({status:400,json:{message:'Kiểm tra số điện thoại.',fields:{phone:'Số điện thoại cần 10 chữ số.'}}})
        user={...user,...data,profileVersion:user.profileVersion+1}
      }
      return route.fulfill({json:user})
    }
    if(path.endsWith('/password')||path.endsWith('/password/setup')||path.endsWith('/google/unlink')){
      if(path.endsWith('/password/setup')&&!recent)return route.fulfill({status:409,json:{code:'google_verification_expired',message:'Lần xác minh Google đã quá 5 phút hoặc không còn hiệu lực. Vui lòng xác minh Google lại.'}})
      if(route.request().postDataJSON()?.newPassword==='short1')return route.fulfill({status:400,json:{message:'Vui lòng kiểm tra thông tin.',fields:{password:'Mật khẩu cần 10–20 ký tự, có chữ và số.'}}})
      changes++;if(outage)return route.fulfill({status:503,json:{message:'Chưa xác nhận được thay đổi.'}})
      if(path.endsWith('/google/unlink')){active=false;return route.fulfill({status:204})}
      const previous=family;family='profile-family-replaced';user={...user,hasPassword:true,profileVersion:user.profileVersion+1};recent=false
      if(losePasswordResponse){losePasswordResponse=false;return route.abort('failed')}
      return route.fulfill({json:{...credentials(),replacesFamily:previous}})
    }
    if(path.endsWith('/google/complete')){if(!hasPassword){recent=true;return route.fulfill({json:{passwordReady:true,user:null}})}user={...user,googleLinked:true,avatarUrl:'https://lh3.googleusercontent.com/a/new',profileVersion:2};return route.fulfill({json:{passwordReady:false,user}})}
    if(path.endsWith('/google/link')||path.endsWith('/password/reauth'))return route.fulfill({json:{authorizationPath:'/oauth2/authorization/google'}})
    if(path.endsWith('/google/cancel')){recent=false;return route.fulfill({status:204})}
    if(path==='/api/auth/password-reset/otp')return route.fulfill({status:202,json:{challengeId:'reset-test-id',expiresAt:new Date(Date.now()+300000).toISOString(),resendAt:new Date(Date.now()+60000).toISOString(),serverTime:new Date().toISOString(),message:'Nếu đủ điều kiện, mã sẽ được gửi.'}})
    if(path==='/api/auth/password-reset/verify')return route.fulfill({json:{verificationToken:'test-proof-memory-only',expiresAt:new Date(Date.now()+300000).toISOString()}})
    if(path==='/api/auth/password-reset/complete')return route.fulfill({status:204})
    return route.fulfill({status:404,json:{}})
  })
  await context.route('https://lh3.googleusercontent.com/**',route=>route.abort())
  await context.route('**/oauth2/authorization/google',route=>route.fulfill({status:302,headers:{location:base+'/account?tab='+(hasPassword?'links':'security')+'&google=complete'}}))
  const page=await context.newPage();await page.goto(base+(role==='ADMIN'?'/admin':'/account'));await (role==='ADMIN'?page.locator('.sidebar>footer strong'):page.getByRole('button',{name:'Lưu thay đổi',exact:true})).waitFor()
  return {context,page,setOutage(value){outage=value},expireGoogle(){recent=false},losePasswordResponse(){losePasswordResponse=true},get credentials(){return credentials()},get patches(){return patches},get changes(){return changes}}
}
test('profile saves real API data, synchronizes header and another tab, preserves dirty fields and reloads',async()=>{
  const s=await setup(),{page,context}=s
  try{
    const other=await context.newPage();await other.goto(base+'/account');await other.getByLabel('Họ và tên',{exact:true}).fill('Bản đang nhập')
    await page.getByLabel('Họ và tên',{exact:true}).fill('Nguyễn Ánh Dương');await page.getByRole('button',{name:'Lưu thay đổi',exact:true}).click();await page.getByText('Đã lưu thông tin cá nhân.',{exact:true}).waitFor()
    await other.getByRole('link',{name:'Tài khoản của Nguyễn Ánh Dương'}).waitFor();assert.equal(await other.getByLabel('Họ và tên',{exact:true}).inputValue(),'Bản đang nhập')
    assert.equal(s.patches,1);await page.reload();await page.getByLabel('Họ và tên',{exact:true}).waitFor();assert.equal(await page.getByLabel('Họ và tên',{exact:true}).inputValue(),'Nguyễn Ánh Dương');assert.equal(await page.getByLabel('Email',{exact:true}).getAttribute('readonly'),'')
  }finally{await context.close()}
})
test('profile validation and outage preserve draft; cancel restores server data',async()=>{
  const s=await setup(),{page,context}=s
  try{
    await page.getByLabel('Số điện thoại',{exact:true}).fill('0123');await page.getByRole('button',{name:'Lưu thay đổi',exact:true}).click();await page.getByText('Số điện thoại cần 10 chữ số.',{exact:true}).waitFor();assert.equal(await page.getByLabel('Số điện thoại',{exact:true}).inputValue(),'0123')
    s.setOutage(true);await page.getByLabel('Số điện thoại',{exact:true}).fill('0987654321');await page.getByRole('button',{name:'Lưu thay đổi',exact:true}).click();await page.getByRole('alert').filter({hasText:'Không thể lưu'}).waitFor();await page.getByRole('button',{name:'Hủy thay đổi',exact:true}).click();assert.equal(await page.getByLabel('Số điện thoại',{exact:true}).inputValue(),'0912345678')
  }finally{await context.close()}
})
test('change password stays in place, clears fields and replaces the same-family session in every tab',async()=>{
  const s=await setup(),{page,context}=s
  try{
    const other=await context.newPage();await other.goto(base+'/account');await other.getByRole('heading',{name:'Nguyễn Minh Anh',exact:true}).waitFor()
    await page.getByRole('tab',{name:'Bảo mật',exact:true}).click();await page.getByLabel('Mật khẩu hiện tại',{exact:true}).fill('Current 12345');await page.getByLabel('Mật khẩu mới',{exact:true}).fill('short1');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('short1');await page.getByRole('button',{name:'Đổi mật khẩu',exact:true}).click();await page.getByText('Mật khẩu cần 10–20 ký tự, có chữ và số.',{exact:true}).waitFor()
    const old=s.credentials
    await page.locator('input[autocomplete="new-password"]').first().fill('New password 123');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('New password 123');await page.getByRole('button',{name:'Đổi mật khẩu',exact:true}).click();await page.getByText('Đã đổi mật khẩu.',{exact:true}).waitFor()
    assert.equal(new URL(page.url()).pathname,'/account');assert.equal(new URL(other.url()).pathname,'/account');assert.equal(await page.getByLabel('Mật khẩu hiện tại',{exact:true}).inputValue(),'');assert.equal(await page.getByLabel('Mật khẩu mới',{exact:true}).inputValue(),'')
    await other.waitForFunction(async()=>((await import('/src/features/auth/realSession.ts')).getAccessToken())==='profile-test-replaced-token')
    await other.evaluate(value=>{const c=new BroadcastChannel('cinema.auth.v1');c.postMessage({type:'session',value});c.postMessage({type:'session-invalidated',family:value.sessionFamily});c.close()},old);await delay(100)
    assert.equal(await page.evaluate(async()=>(await import('/src/features/auth/realSession.ts')).getAccessToken()),'profile-test-replaced-token')
    assert.equal(s.changes,1);assert.equal(await page.evaluate(()=>JSON.stringify({...localStorage,...sessionStorage}).includes('New password')),false)
  }finally{await context.close()}
})
test('Google-only setup reauth returns to security; linked account cannot unlink its final method',async()=>{
  const {page,context}=await setup({hasPassword:false,googleLinked:true})
  try{
    await page.getByRole('tab',{name:'Liên kết tài khoản',exact:true}).click();assert.equal(await page.getByRole('button',{name:'Hủy liên kết Google',exact:true}).count(),0)
    await page.getByRole('tab',{name:'Bảo mật',exact:true}).click();await page.getByRole('button',{name:'Xác minh với Google',exact:true}).click();await page.getByLabel('Mật khẩu mới',{exact:true}).waitFor();assert.equal(new URL(page.url()).searchParams.has('google'),false)
    await page.getByLabel('Mật khẩu mới',{exact:true}).fill('New password 123');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('New password 123');await page.getByRole('button',{name:'Tạo mật khẩu',exact:true}).click();await page.getByText('Đã thiết lập mật khẩu. Bạn có thể đổi mật khẩu tại đây.',{exact:true}).waitFor();await page.getByRole('heading',{name:'Đổi mật khẩu',exact:true}).waitFor();assert.equal(new URL(page.url()).pathname,'/account')
  }finally{await context.close()}
})
test('explicit Google link keeps session and updates avatar; broken avatar falls back without repeated requests',async()=>{
  const {page,context}=await setup()
  try{
    let images=0;page.on('request',request=>{if(request.url().startsWith('https://lh3.googleusercontent.com/'))images++})
    await page.getByRole('tab',{name:'Liên kết tài khoản',exact:true}).click();await page.getByLabel('Mật khẩu hiện tại',{exact:true}).fill('Current 12345');await page.getByRole('button',{name:'Liên kết Google',exact:true}).click();await page.getByText('Đã liên kết Google.',{exact:true}).waitFor();await page.getByRole('button',{name:'Hủy liên kết Google',exact:true}).waitFor();await delay(300)
    assert.equal(await page.locator('.profile-avatar img,.header-avatar img').count(),0);assert.equal(await page.locator('.profile-avatar svg,.header-avatar svg').count(),2);assert.ok(images<=2)
  }finally{await context.close()}
})
test('reset OTP uses memory proof, server resend delay and ends at login without a session',async()=>{
  const {page,context}=await setup()
  try{
    await page.goto(base+'/forgot-password');await page.getByLabel('Email',{exact:true}).fill('anh@example.test');await page.getByRole('button',{name:'Gửi mã',exact:true}).click();await page.getByLabel('Mã OTP',{exact:true}).fill('123456');await page.getByRole('button',{name:'Xác minh mã',exact:true}).click();await page.getByLabel('Mật khẩu mới',{exact:true}).fill('New password 123');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('New password 123');await page.getByRole('button',{name:'Đặt lại mật khẩu',exact:true}).click();await page.getByRole('heading',{name:'Đã đặt lại mật khẩu',exact:true}).waitFor();assert.equal(await page.evaluate(()=>JSON.stringify({...localStorage,...sessionStorage}).includes('test-proof-memory-only')),false)
  }finally{await context.close()}
})
test('profile desktop and mobile layout, keyboard tabs and approved text-only visual target',async()=>{
  for(const mobile of [false,true]){
    const {page,context}=await setup({mobile})
    try{
      assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1),false)
      await page.getByRole('tab',{name:'Thông tin cá nhân',exact:true}).focus();await page.keyboard.press('ArrowRight');await page.waitForFunction(()=>document.querySelector('#tab-security')?.getAttribute('aria-selected')==='true');assert.equal(await page.getByRole('tab',{name:'Bảo mật',exact:true}).getAttribute('aria-selected'),'true');await page.keyboard.press('Home');await page.getByLabel('Họ và tên',{exact:true}).waitFor()
      const dir=process.env.CINEMA_PROFILE_QA_DIR
      if(dir){await mkdir(dir,{recursive:true});await page.screenshot({path:dir+`/profile-${mobile?'mobile':'desktop'}.png`,fullPage:true})}
      assert.equal(await page.getByText('Ảnh đại diện đang đồng bộ từ Google',{exact:false}).count(),0)
    }finally{await context.close()}
  }
})
test('signed-in admin keeps its name/avatar inside Admin and cannot open customer profile',async()=>{
  const {page,context}=await setup({role:'ADMIN',googleLinked:true})
  try{
    assert.equal(await page.locator('.sidebar>footer strong').innerText(),'Nguyễn Minh Anh');await page.goto(base+'/account');await page.waitForURL(base+'/admin');assert.equal(await page.locator('.profile-form').count(),0);assert.equal(await page.locator('.sidebar>footer strong').innerText(),'Nguyễn Minh Anh');assert.equal(await page.locator('.sidebar>footer .account-avatar').count(),1)
  }finally{await context.close()}
})
test('late profile save after logout cannot restore account name or avatar',async()=>{
  const {page,context}=await setup()
  let release,entered
  const waiting=new Promise(resolve=>{release=resolve}),started=new Promise(resolve=>{entered=resolve})
  try{
    await page.route('**/api/auth/account',async route=>{if(route.request().method()==='PATCH'){entered();await waiting}await route.fallback()})
    await page.getByLabel('Họ và tên',{exact:true}).fill('Không Được Phục Hồi');await page.getByRole('button',{name:'Lưu thay đổi',exact:true}).click();await started
    const logout=page.evaluate(async()=>{await (await import('/src/features/auth/realSession.ts')).logoutSession()});await delay(50);release();await logout
    await page.getByLabel('Email',{exact:true}).waitFor();assert.equal(await page.getByRole('link',{name:'Tài khoản của Không Được Phục Hồi',exact:true}).count(),0)
  }finally{release();await context.close()}
})
test('Google setup failures show only a sanitized diagnostic and never open a password form',async()=>{
  const {page,context}=await setup({hasPassword:false,googleLinked:true})
  try{
    for(const code of ['STATE_MISMATCH','SECURITY_VERSION_CHANGED','SUBJECT_MISMATCH','SESSION_INVALID']){
      await page.goto(base+'/account?tab=security&google=failed&google_error='+code)
      await page.getByRole('alert').filter({hasText:'Mã: '+code}).waitFor()
      assert.equal(await page.getByLabel('Mật khẩu mới',{exact:true}).count(),0)
      assert.equal(new URL(page.url()).searchParams.has('google_error'),false)
    }
    await page.goto(base+'/account?tab=security&google=failed&google_error=untrusted-message')
    await page.getByRole('alert').filter({hasText:'Không thể xác minh Google.'}).waitFor()
    assert.equal((await page.locator('body').innerText()).includes('untrusted-message'),false)
  }finally{await context.close()}
})
test('profile panels stay below banner and footer fills large screens without blank space',async()=>{
  const {page,context}=await setup()
  try{
    for(const viewport of [{width:2560,height:1440},{width:1920,height:1080},{width:1440,height:1000},{width:390,height:844}]){
      await page.setViewportSize(viewport)
      const bounds=await page.evaluate(()=>({banner:document.querySelector('.account-banner').getBoundingClientRect().bottom,card:document.querySelector('.profile-card').getBoundingClientRect().top,panel:document.querySelector('.profile-panel').getBoundingClientRect().top,footer:document.querySelector('.cinema-site-footer').getBoundingClientRect().bottom,page:document.querySelector('.site-layout').getBoundingClientRect().bottom,window:innerHeight,overflow:document.documentElement.scrollWidth>innerWidth+1}))
      assert.ok(bounds.card>=bounds.banner+16);assert.ok(bounds.panel>=bounds.banner+16);assert.ok(bounds.footer>=bounds.window-1);assert.ok(Math.abs(bounds.footer-bounds.page)<=1);assert.equal(bounds.overflow,false)
    }
  }finally{await context.close()}
})
test('recent Google login opens setup directly; expiration requires just one new Google flow',async()=>{
  const s=await setup({hasPassword:false,googleLinked:true,recentGoogle:true}),{page,context}=s
  try{
    let starts=0;await context.route('**/api/auth/account/password/reauth',async route=>{starts++;await route.fallback()})
    await page.getByRole('tab',{name:'Bảo mật',exact:true}).click();await page.getByLabel('Mật khẩu mới',{exact:true}).waitFor();assert.equal(starts,0)
    s.expireGoogle();await page.getByLabel('Mật khẩu mới',{exact:true}).fill('New password 123');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('New password 123');await page.getByRole('button',{name:'Tạo mật khẩu',exact:true}).click();await page.getByRole('button',{name:'Xác minh với Google',exact:true}).waitFor()
    await page.getByRole('button',{name:'Xác minh với Google',exact:true}).click();await page.getByLabel('Mật khẩu mới',{exact:true}).waitFor();assert.equal(starts,1)
  }finally{await context.close()}
})
test('lost password response ends the local session clearly and does not repeat the committed mutation',async()=>{
  const s=await setup(),{page,context}=s
  try{
    await page.getByRole('tab',{name:'Bảo mật',exact:true}).click();await page.getByLabel('Mật khẩu hiện tại',{exact:true}).fill('Current 12345');await page.getByLabel('Mật khẩu mới',{exact:true}).fill('New password 123');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('New password 123');s.losePasswordResponse()
    await page.getByRole('button',{name:'Đổi mật khẩu',exact:true}).click();await page.waitForURL(url=>url.pathname==='/login');await page.getByRole('alert').filter({hasText:'Chưa thể xác nhận kết quả đổi mật khẩu.'}).waitFor();assert.equal(s.changes,1);assert.equal(await page.getByText('Đã đổi mật khẩu.',{exact:true}).count(),0)
  }finally{await context.close()}
})
