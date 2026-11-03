import { testEnvironment } from './testEnvironment.mjs'
import {test,before,after} from 'node:test'
import assert from 'node:assert/strict'
import {spawn} from 'node:child_process'
import {setTimeout as delay} from 'node:timers/promises'
import {chromium} from 'playwright'
const base='http://127.0.0.1:4234'
let server,browser
before(async()=>{
 server=spawn(process.execPath,['--preserve-symlinks','scripts/vite.mjs','dev','--host','127.0.0.1','--port','4234','--strictPort'],{stdio:'ignore',env:{...process.env,...testEnvironment,VITE_CINEMA_AUTH_SOURCE:'api',VITE_CINEMA_ADMIN_DATA_SOURCE:'mock',VITE_CINEMA_ADMIN_ACCOUNT_SOURCE:'api',VITE_CINEMA_ADMIN_MOVIE_SOURCE:'mock',VITE_API_BASE_URL:base,CINEMA_VITE_CACHE_DIR:'node_modules/.tmp/admin-accounts-4234'}})
 for(let i=0;i<150;i++){try{if((await fetch(base)).ok)break}catch{/* starting */}await delay(100)}
 browser=await chromium.launch({headless:true})
})
after(async()=>{await browser?.close();server?.kill()})
async function setup(){
 const context=await browser.newContext({reducedMotion:'reduce'}),page=await context.newPage(),errors=[],calls=[]
 page.setDefaultTimeout(8000);page.on('pageerror',e=>errors.push(e.message))
 let records=Array.from({length:23},(_,i)=>({accountId:String(9007199254740991n+BigInt(i)),fullName:i===0?'Nguyễn Ánh':'Khách '+i,email:`customer-${i}@example.test`,phone:'0912345678',role:i===22?'ADMIN':'CUSTOMER',status:'ACTIVE',dateOfBirth:null,avatarUrl:i===0?'https://lh3.googleusercontent.com/missing-test-avatar':null,emailVerified:true,hasPassword:true,googleLinked:false,createdAt:'2026-10-30T01:00:00Z',updatedAt:'2026-10-30T01:00:00Z',revision:'0',lastStatusChange:null}))
 let failure=false,mutation='ok',active=true,delaySearch=false,revision=0,csrfDelay=0
 const user={accountId:'20',fullName:'Admin Test',email:'admin@example.test',role:'ADMIN'}
 await context.route('https://lh3.googleusercontent.com/**',r=>r.abort())
 await context.route('**/api/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname
  if(!path.startsWith('/api/'))return route.continue()
  if(path==='/api/auth/csrf'){if(csrfDelay)await delay(csrfDelay);return route.fulfill({json:{token:'csrf-test',headerName:'X-XSRF-TOKEN'}})}
  if(path==='/api/auth/refresh'||path==='/api/auth/login')return route.fulfill(active?{json:{accessToken:'memory-only',expiresAt:new Date(Date.now()+900000).toISOString(),sessionFamily:'test-family',user}}:{status:401,json:{}})
  if(path==='/api/auth/logout'){active=false;return route.fulfill({status:204})}
  if(path.startsWith('/api/admin/accounts')){
   calls.push({method:request.method(),path,query:Object.fromEntries(url.searchParams),body:request.postDataJSON(),csrf:request.headers()['x-xsrf-token']})
   if(path==='/api/admin/accounts'){
    if(failure)return route.fulfill({status:503,json:{message:'Lỗi danh sách test'}})
    const keyword=url.searchParams.get('keyword')||''
    if(delaySearch&&keyword==='cũ')await delay(600)
    let rows=records.filter(a=>[a.fullName,a.email,a.phone].some(v=>v.toLocaleLowerCase('vi').includes(keyword.toLocaleLowerCase('vi'))))
    for(const key of ['role','status'])if(url.searchParams.get(key))rows=rows.filter(a=>a[key]===url.searchParams.get(key))
    const page=Number(url.searchParams.get('page')),size=Number(url.searchParams.get('size'))
    return route.fulfill({json:{items:rows.slice(page*size,(page+1)*size),total:rows.length,page,size}})
   }
   const a=records.find(a=>a.accountId===path.split('/')[4])
   if(!a)return route.fulfill({status:404,json:{message:'Không tìm thấy'}})
   if(request.method()==='POST'){
    if(mutation==='conflict'){a.status='LOCKED';a.revision=String(++revision);return route.fulfill({status:409,json:{code:'account_changed'}})}
    a.status=a.status==='ACTIVE'?'LOCKED':'ACTIVE';a.revision=String(++revision);a.lastStatusChange={action:a.status==='LOCKED'?'ACCOUNT_ACTIVE_TO_LOCKED':'ACCOUNT_LOCKED_TO_ACTIVE',reason:request.postDataJSON().reason,occurredAt:'2026-10-30T02:00:00Z'}
    if(mutation==='lost')return route.abort()
   }
   return route.fulfill({json:a})
  }
  return route.fulfill({status:404,json:{}})
 })
 await page.goto(base+'/admin/accounts');try{await page.getByText('23 tài khoản',{exact:true}).first().waitFor()}catch{throw new Error('Account setup failed: '+JSON.stringify(errors)+'; '+(await page.locator('body').innerText()).slice(0,250))}
 return {context,page,calls,errors,setFailure:v=>{failure=v},setMutation:v=>{mutation=v},delaySearch:()=>{delaySearch=true},empty:()=>{records=[]},delayCsrf:()=>{csrfDelay=300}}
}
test('API accounts independent of demo: server query, paging, sort, stale search and real empty/error',async()=>{
 const {context,page,calls,errors,setFailure,delaySearch}=await setup()
 try{
  assert.equal(await page.getByRole('tab').count(),0)
  assert.equal(await page.getByText('Phiên đăng nhập',{exact:true}).count(),0)
  assert.equal(await page.getByText('Xác minh đăng ký',{exact:true}).count(),0)
  assert.equal(await page.locator('tbody tr').count(),20)
  assert.equal(await page.getByRole('button',{name:/Xuất/}).count(),0)
  await page.getByRole('button',{name:'Trang sau',exact:true}).click();await page.waitForFunction(()=>document.querySelector('tbody')?.children.length===3)
  assert.equal(calls.at(-1).query.page,'1')
  await page.getByLabel('Vai trò',{exact:true}).selectOption('ADMIN');await page.getByText('1 tài khoản',{exact:true}).first().waitFor()
  assert.equal(calls.at(-1).query.page,'0')
  await page.getByLabel('Vai trò',{exact:true}).selectOption('');await Promise.all([page.waitForResponse(r=>new URL(r.url()).searchParams.get('sort')==='fullName,asc'),page.getByRole('button',{name:'Khách hàng',exact:true}).click()])
  delaySearch();await page.getByRole('textbox',{name:'Tìm trong danh sách'}).fill('cũ');await delay(350);await page.getByRole('textbox',{name:'Tìm trong danh sách'}).fill('Nguyễn');await page.getByText('Nguyễn Ánh',{exact:true}).waitFor();await delay(700)
  assert.equal(await page.locator('tbody tr').count(),1)
  await page.getByRole('textbox',{name:'Tìm trong danh sách'}).fill('không tồn tại');await page.getByRole('heading',{name:'Không có dữ liệu phù hợp'}).waitFor()
  setFailure(true);await page.getByRole('button',{name:'Tải lại dữ liệu trang'}).click();await page.getByText('Lỗi danh sách test').waitFor()
  assert.equal(await page.locator('tbody tr').count(),0)
  setFailure(false);await page.getByRole('button',{name:'Thử lại',exact:true}).click();await page.getByRole('heading',{name:'Không có dữ liệu phù hợp'}).waitFor()
  await page.goto(base+'/admin/movies');await page.getByRole('heading',{name:'Phim',exact:true}).waitFor();assert.ok(await page.locator('tbody tr').count()>0)
  assert.deepEqual(errors,[])
 }finally{await context.close()}
})
test('detail read-only, avatar fallback, lock/unlock reason/confirmation, filter removal and protected Admin',async()=>{
 const {context,page,calls,errors}=await setup()
 try{
  await page.getByLabel('Trạng thái',{exact:true}).selectOption('ACTIVE')
  await page.getByRole('button',{name:'Xem chi tiết Nguyễn Ánh',exact:true}).click();const sheet=page.locator('dialog.sheet');await sheet.getByRole('heading',{name:'Nguyễn Ánh',exact:true}).waitFor()
  assert.equal(await sheet.getByRole('button',{name:'Chỉnh sửa',exact:true}).count(),0)
  await page.getByRole('button',{name:'Khóa tài khoản',exact:true}).click();await page.getByLabel('Lý do',{exact:true}).waitFor()
  assert.equal(await page.getByRole('button',{name:'Xác nhận khóa',exact:true}).isDisabled(),true)
  assert.equal(await page.getByLabel('Lý do',{exact:true}).evaluate(e=>e===document.activeElement),true)
  await page.getByLabel('Lý do',{exact:true}).fill('  Lý do kiểm thử  ')
  await page.getByRole('button',{name:'Xác nhận khóa',exact:true}).evaluate(b=>{b.click();b.click()})
  await page.getByRole('button',{name:'Mở khóa tài khoản',exact:true}).waitFor()
  assert.equal(calls.filter(c=>c.method==='POST').length,1)
  const change=calls.find(c=>c.method==='POST');assert.equal(change.csrf,'csrf-test');assert.equal(change.body.reason,'Lý do kiểm thử');assert.equal(change.body.revision,'0')
  await page.getByRole('button',{name:'Đóng bảng chi tiết'}).click();await page.getByText('22 tài khoản',{exact:true}).first().waitFor();assert.equal(await page.getByText('Nguyễn Ánh',{exact:true}).count(),0)
  await page.getByLabel('Trạng thái',{exact:true}).selectOption('LOCKED');await page.getByRole('button',{name:'Xem chi tiết Nguyễn Ánh',exact:true}).click();await page.getByRole('button',{name:'Mở khóa tài khoản',exact:true}).click();await page.getByLabel('Lý do',{exact:true}).fill('Đã xác nhận');await page.getByRole('button',{name:'Xác nhận mở khóa',exact:true}).click();await page.getByRole('button',{name:'Khóa tài khoản',exact:true}).waitFor()
  await page.keyboard.press('Escape');await sheet.waitFor({state:'hidden'});await page.getByLabel('Trạng thái',{exact:true}).selectOption('');await page.getByLabel('Vai trò',{exact:true}).selectOption('ADMIN');await page.getByRole('button',{name:'Xem chi tiết Khách 22',exact:true}).click();await sheet.getByText('Quản trị viên',{exact:true}).waitFor();assert.equal(await sheet.getByRole('button',{name:/^(Khóa|Mở khóa) tài khoản$/}).count(),0)
  for(const width of [1440,390]){await page.setViewportSize({width,height:900});assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));for(let i=0;i<12;i++){await page.keyboard.press('Tab');assert.equal(await page.evaluate(()=>!!document.activeElement.closest('dialog')),true)}}
  assert.deepEqual(errors,[])
 }finally{await context.close()}
})
test('conflict and lost response re-read state without repeating mutation or fake success',async()=>{
 for(const mode of ['conflict','lost']){
  const {context,page,calls,setMutation}=await setup()
  try{
   setMutation(mode);await page.getByRole('button',{name:'Xem chi tiết Nguyễn Ánh',exact:true}).click();await page.getByRole('button',{name:'Khóa tài khoản',exact:true}).click();await page.getByLabel('Lý do',{exact:true}).fill('test');await page.getByRole('button',{name:'Xác nhận khóa',exact:true}).click()
   await page.getByRole('alert').filter({hasText:mode==='conflict'?'Dữ liệu tài khoản đã thay đổi':'Chưa thể xác nhận kết quả'}).waitFor();await page.getByRole('button',{name:'Mở khóa tài khoản',exact:true}).waitFor()
   assert.equal(calls.filter(c=>c.method==='POST').length,1)
   assert.equal(await page.getByText('Đã khóa tài khoản.',{exact:true}).count(),0)
  }finally{await context.close()}
 }
})
test('locking the final filtered page returns to a valid page with server totals',async()=>{
 const {context,page}=await setup()
 try{
  await page.getByLabel('Vai trò',{exact:true}).selectOption('CUSTOMER');await page.getByLabel('Trạng thái',{exact:true}).selectOption('ACTIVE')
  await page.getByText('22 tài khoản',{exact:true}).first().waitFor();await page.getByRole('button',{name:'Trang sau',exact:true}).click()
  for(const name of ['Khách 20','Khách 21']){
   await page.getByRole('button',{name:'Xem chi tiết '+name,exact:true}).click();await page.getByRole('button',{name:'Khóa tài khoản',exact:true}).click();await page.getByLabel('Lý do',{exact:true}).fill('test');await page.getByRole('button',{name:'Xác nhận khóa',exact:true}).click();await page.getByRole('button',{name:'Mở khóa tài khoản',exact:true}).waitFor();await page.getByRole('button',{name:'Đóng bảng chi tiết'}).click()
  }
  await page.getByText('20 tài khoản · Trang 1',{exact:true}).waitFor();assert.equal(await page.locator('tbody tr').count(),20)
 }finally{await context.close()}
})
test('logout during CSRF preparation cancels the old-session mutation and clears private UI',async()=>{
 const {context,page,calls,delayCsrf}=await setup()
 try{
  delayCsrf()
  await page.evaluate(async()=>{
   const auth=await import('/src/features/auth/realSession.ts')
   const request=auth.authenticatedPost('/api/admin/accounts/9007199254740991/lock',{reason:'test',expectedState:'ACTIVE',revision:'0'}).catch(()=>{})
   await new Promise(resolve=>setTimeout(resolve,100));await auth.logoutSession();await request
  })
  await page.getByRole('button',{name:'Đăng nhập',exact:true}).waitFor();assert.equal(calls.filter(c=>c.method==='POST').length,0);assert.equal(await page.getByText('Nguyễn Ánh',{exact:true}).count(),0)
 }finally{await context.close()}
})
