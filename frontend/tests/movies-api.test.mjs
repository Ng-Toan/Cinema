import { testEnvironment } from './testEnvironment.mjs'

test('API seat map keeps twenty positions on one line and aligns Couple across two columns', async () => {
 const { page, context } = await setup(false)
 try {
  await page.route(base+'/api/auth/refresh',r=>r.fulfill({json:{accessToken:'test-customer-memory',expiresAt:new Date(Date.now()+900000).toISOString(),sessionFamily:'customer-family',user:{accountId:'2',role:'CUSTOMER',fullName:'Khách Test',email:'customer@example.test'}}}))
  const seats = ['A','B'].flatMap(row=>Array.from({length:row==='A'?20:10},(_,index)=>{
   const places=row==='A'?1:2, number=index*places+1, code=row+String(number).padStart(2,'0')
   return {id:code,code,row,number,places,type:places===1?'Thường':'Đôi',price:places===1?80000:180000,status:'AVAILABLE'}
  }))
  await page.route(base+'/api/seat-holds/showtimes/7',r=>r.fulfill({json:{title:'Phim QA',room:'Phòng 01',startAt:'2099-12-31T13:00:00Z',closesAt:'2099-12-31T12:45:00Z',serverNow:new Date().toISOString(),open:true,seats,order:null}}))
  for(const width of [1440,390]){
   await page.setViewportSize({width,height:850})
   await page.goto(base+'/booking?showtimeId=7')
   await page.getByRole('button',{name:/^A20,/}).waitFor()
   const bounds=await page.locator('.api-hold-row').evaluateAll(rows=>rows.map(row=>[...row.querySelectorAll('button')].map(button=>{
    const {x,y,right}=button.getBoundingClientRect()
    return {x,y,right}
   })))
   assert.ok(bounds[0].every(seat=>seat.y===bounds[0][0].y))
   assert.ok(bounds[0][4].x-bounds[0][3].right>bounds[0][1].x-bounds[0][0].right)
   assert.equal(bounds[1][0].x,bounds[0][0].x)
   assert.equal(bounds[1][0].right,bounds[0][1].right)
   assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth))
   await page.getByRole('button',{name:/^A01,/}).click()
   await page.getByRole('button',{name:/^B01,/}).click()
   const summary=page.getByRole('complementary')
   assert.match(await summary.getByRole('region',{name:'Ghế đã chọn'}).innerText(),/Thường · 1 chỗ/)
   assert.match(await summary.getByRole('region',{name:'Ghế đã chọn'}).innerText(),/Couple · 2 chỗ/)
   assert.match(await summary.innerText(),/260\.000/)
   assert.equal(await page.locator('.api-hold-key .hold-type-swatch').count(),2)
  }
 } finally {await context.close()}
})
import {test,before,after} from 'node:test'
import assert from 'node:assert/strict'
import {spawn} from 'node:child_process'
import {setTimeout as delay} from 'node:timers/promises'
import {chromium} from 'playwright'
const base='http://127.0.0.1:4246';let server,browser
before(async()=>{server=spawn(process.execPath,['--preserve-symlinks','scripts/vite.mjs','dev','--host','127.0.0.1','--port','4246','--strictPort'],{stdio:'ignore',env:{...process.env,...testEnvironment,VITE_CINEMA_AUTH_SOURCE:'api',VITE_CINEMA_ADMIN_MOVIE_SOURCE:'api',VITE_CINEMA_CATALOGUE_SOURCE:'api',VITE_CINEMA_ADMIN_DATA_SOURCE:'mock',VITE_API_BASE_URL:base,CINEMA_VITE_CACHE_DIR:'node_modules/.tmp/movies-api-4246'}});for(let i=0;i<150;i++){try{if((await fetch(base)).ok)break}catch{/* starting */}await delay(100)}browser=await chromium.launch({headless:true})})
after(async()=>{await browser?.close();server?.kill()})
const movie={id:'9007199254740993',title:'Phim thật API',description:'Nội dung thật',director:'Đạo diễn Việt',durationMinutes:120,releaseDate:'2099-12-31',ageRating:'T13',country:'Việt Nam',language:null,genres:[{id:'25',name:'Hành động'}],posterUrl:null,backdropUrl:null,trailerVideoId:'dQw4w9WgXcQ',publication:'DRAFT',status:'soon',version:'0',hasShowtime:false}
async function setup(admin=true,publication='DRAFT'){const context=await browser.newContext({reducedMotion:'reduce'}),page=await context.newPage(),calls=[],errors=[];page.on('pageerror',e=>errors.push(e.message));let active=admin,failure=false,conflict=false,lost=false,deleted=false;
 await context.route('https://**',r=>r.abort());await context.route(base+'/api/**',async route=>{const req=route.request(),u=new URL(req.url()),p=u.pathname;calls.push({path:p,method:req.method(),query:Object.fromEntries(u.searchParams),csrf:req.headers()['x-xsrf-token']});if(p==='/api/auth/csrf')return route.fulfill({json:{token:'test-csrf',headerName:'X-XSRF-TOKEN'}});if(p==='/api/auth/refresh')return route.fulfill(active?{json:{accessToken:'test-memory',expiresAt:new Date(Date.now()+900000).toISOString(),sessionFamily:'test-family',user:{accountId:'1',role:'ADMIN',fullName:'Admin Test'}}}:{status:401,json:{}});if(p==='/api/auth/logout'){active=false;return route.fulfill({status:204})}if(p==='/api/showtimes')return route.fulfill({json:[]});if(p.endsWith('/genres'))return route.fulfill({json:movie.genres});if(p==='/api/admin/movies'||p==='/api/movies'){if(failure)return route.fulfill({status:503,json:{message:'Catalogue unavailable'}});const items=deleted||u.searchParams.get('keyword')==='empty'?[]:[{...movie,posterUrl:admin?null:'/api/movie-assets/test',publication:admin?publication:'PUBLISHED',canDelete:publication!=='PUBLISHED',deleteBlockedReason:publication==='PUBLISHED'?'Phim đang công bố không thể xóa. Vui lòng ẩn phim trước.':null}];return route.fulfill({json:{items,total:items.length,page:0,size:20}})}if(p.endsWith('/'+movie.id)){if(req.method()==='PATCH'){if(conflict)return route.fulfill({status:409,json:{message:'Phim đã thay đổi.'}});if(lost)return route.abort();assert.equal(req.headers()['x-xsrf-token'],'test-csrf');publication=req.postDataJSON().status}if(req.method()==='DELETE'&&!failure)deleted=true;if(failure)return route.fulfill({status:404,json:{message:'Không tìm thấy phim.'}});return route.fulfill({json:{...movie,posterUrl:admin?null:'/api/movie-assets/test',publication:admin?publication:'PUBLISHED',canDelete:publication!=='PUBLISHED',deleteBlockedReason:publication==='PUBLISHED'?'Phim đang công bố không thể xóa. Vui lòng ẩn phim trước.':null}})}return route.fulfill({status:404,json:{}})});
 return {context,page,calls,errors,fail:v=>{failure=v},conflict:v=>{conflict=v},lost:v=>{lost=v}}
}
test('movie Admin uses server filters, no genre CRUD, empty/error and conflict never overwrite drafts',async()=>{const s=await setup();const {context,page,calls,errors}=s;try{await page.goto(base+'/admin/movies');await page.getByText(movie.title,{exact:true}).waitFor();assert.equal(await page.getByRole('tab').count(),0);await page.getByLabel('Tìm phim',{exact:true}).fill('empty');await page.getByText('Chưa có phim phù hợp.',{exact:true}).waitFor();assert.ok(calls.some(c=>c.query.keyword==='empty'));await page.getByLabel('Tìm phim',{exact:true}).fill('');await page.getByRole('button',{name:'Xem / chỉnh sửa',exact:true}).click();await page.getByLabel('Tên phim',{exact:true}).fill('Bản đang sửa');s.conflict(true);await page.getByRole('button',{name:'Lưu phim',exact:true}).click();await page.getByText('Phim đã thay đổi.',{exact:true}).waitFor();assert.equal(await page.getByLabel('Tên phim',{exact:true}).inputValue(),'Bản đang sửa');assert.equal(await page.getByRole('button',{name:'Lưu phim',exact:true}).isDisabled(),true);await page.getByRole('button',{name:'Tải lại dữ liệu máy chủ',exact:true}).click();await page.locator('.swal2-popup').getByRole('button',{name:'Tải lại',exact:true}).click();await page.waitForFunction(()=>document.querySelector('input[maxlength="200"]')?.value==='Phim thật API');assert.deepEqual(errors,[])}finally{await context.close()}})
test('movie lost mutation response is not retried and cannot submit blindly',async()=>{const s=await setup();try{await s.page.goto(base+'/admin/movies');await s.page.getByRole('button',{name:'Xem / chỉnh sửa',exact:true}).click();await s.page.getByLabel('Tên phim',{exact:true}).fill('Không được lặp');s.lost(true);await s.page.getByRole('button',{name:'Lưu phim',exact:true}).click();await s.page.getByRole('button',{name:'Tải lại dữ liệu máy chủ',exact:true}).waitFor();assert.equal(s.calls.filter(c=>c.method==='PATCH').length,1);assert.equal(await s.page.getByRole('button',{name:'Lưu phim',exact:true}).isDisabled(),true)}finally{await s.context.close()}})
test('public API catalogue never falls back to demo; real detail has YouTube modal and no demo booking',async()=>{const s=await setup(false);try{await s.page.goto(base+'/movies/'+movie.id);await s.page.getByRole('heading',{name:movie.title,exact:true}).waitFor();await s.page.getByText('Đạo diễn: Đạo diễn Việt',{exact:true}).waitFor();assert.equal(await s.page.locator('iframe').count(),0);await s.page.getByRole('button',{name:'Xem trailer',exact:true}).click();await s.page.locator('iframe').waitFor();await s.page.keyboard.press('Escape');assert.equal(await s.page.locator('iframe').count(),0);await s.page.getByText('Chưa có suất chiếu cho ngày này. Bạn có thể chọn ngày khác.',{exact:true}).waitFor();await s.page.route(base+'/api/auth/refresh',r=>r.fulfill({json:{accessToken:'test-customer-memory',expiresAt:new Date(Date.now()+900000).toISOString(),sessionFamily:'customer-family',user:{accountId:'2',role:'CUSTOMER',fullName:'Khách Test',email:'customer@example.test'}}}));await s.page.goto(base+'/booking?movieId='+movie.id+'&showtimeId=demo');await s.page.getByText('Suất chiếu không hợp lệ.',{exact:false}).waitFor();s.fail(true);await s.page.goto(base+'/movies/'+movie.id);await s.page.getByRole('heading',{name:'Chưa thể mở bộ phim này',exact:true}).waitFor();assert.equal(await s.page.getByRole('heading',{name:movie.title,exact:true}).count(),0);assert.deepEqual(s.errors,[])}finally{await s.context.close()}})

test('movie status options follow loaded record and publication refresh removes draft choice',async()=>{for(const status of ['DRAFT','PUBLISHED','INACTIVE']){const s=await setup(true,status);try{await s.page.goto(base+'/admin/movies');await s.page.getByRole('button',{name:'Xem / chỉnh sửa',exact:true}).click();const select=s.page.getByLabel('Công bố',{exact:true});await select.waitFor();assert.deepEqual(await select.locator('option').evaluateAll(nodes=>nodes.map(n=>n.value)),status==='DRAFT'?['DRAFT','PUBLISHED']:['PUBLISHED','INACTIVE']);if(status==='DRAFT'){await select.selectOption('PUBLISHED');assert.deepEqual(await select.locator('option').evaluateAll(nodes=>nodes.map(n=>n.value)),['DRAFT','PUBLISHED']);await s.page.getByRole('button',{name:'Lưu phim',exact:true}).click();await s.page.locator('dialog.sheet').waitFor({state:'hidden'});await s.page.getByRole('button',{name:'Xem / chỉnh sửa',exact:true}).click();await s.page.getByLabel('Công bố',{exact:true}).waitFor();assert.deepEqual(await s.page.getByLabel('Công bố',{exact:true}).locator('option').evaluateAll(nodes=>nodes.map(n=>n.value)),['PUBLISHED','INACTIVE']);}if(status==='PUBLISHED'){assert.equal(await s.page.getByRole('button',{name:'Xóa phim',exact:true}).isDisabled(),true);await s.page.getByText('Phim đang công bố không thể xóa. Vui lòng ẩn phim trước.',{exact:true}).waitFor();}}finally{await s.context.close()}}})
test('delete confirmation includes title; cancel never mutates; failure preserves form and success closes it',async()=>{const s=await setup(true,'INACTIVE');try{await s.page.goto(base+'/admin/movies');await s.page.getByRole('button',{name:'Xem / chỉnh sửa',exact:true}).click();await s.page.getByLabel('Tên phim',{exact:true}).waitFor();await s.page.getByRole('button',{name:'Xóa phim',exact:true}).click();assert.ok((await s.page.locator('.swal2-html-container').innerText()).includes(movie.title));await s.page.locator('.swal2-popup').getByRole('button',{name:'Hủy',exact:true}).click();assert.equal(s.calls.filter(c=>c.method==='DELETE').length,0);s.fail(true);await s.page.getByRole('button',{name:'Xóa phim',exact:true}).click();await s.page.locator('.swal2-popup').getByRole('button',{name:'Xóa phim',exact:true}).click();await s.page.getByText('Không tìm thấy phim.',{exact:true}).waitFor();assert.equal(await s.page.getByLabel('Tên phim',{exact:true}).inputValue(),movie.title);s.fail(false);await s.page.getByRole('button',{name:'Xóa phim',exact:true}).click();await s.page.locator('.swal2-popup').getByRole('button',{name:'Xóa phim',exact:true}).click();await s.page.locator('dialog.sheet').waitFor({state:'hidden'});await s.page.getByText('Chưa có phim phù hợp.',{exact:true}).waitFor();}finally{await s.context.close()}})

test('discard alert keeps dirty form on cancel and closes only after explicit confirmation',async()=>{const s=await setup();try{let native=0;s.page.on('dialog',async d=>{native++;await d.dismiss()});await s.page.goto(base+'/admin/movies');await s.page.getByRole('button',{name:'Xem / chỉnh sửa',exact:true}).click();await s.page.getByLabel('Tên phim',{exact:true}).fill('Bản chưa lưu');await s.page.getByRole('button',{name:'Đóng bảng chi tiết',exact:true}).click();await s.page.locator('.swal2-popup').getByRole('button',{name:'Hủy',exact:true}).click();assert.equal(await s.page.getByLabel('Tên phim',{exact:true}).inputValue(),'Bản chưa lưu');await s.page.getByRole('button',{name:'Đóng bảng chi tiết',exact:true}).click();await s.page.locator('.swal2-popup').getByRole('button',{name:'Bỏ thay đổi',exact:true}).click();await s.page.locator('dialog.sheet').waitFor({state:'hidden'});assert.equal(native,0);}finally{await s.context.close()}})
test('public showtimes use Vietnam date and movie filter, omit started shows and link to the real booking route', async () => {
 const { context, page } = await setup(false)
 try {
  const date = '2099-12-31'
  const future = { id: '7', movieId: movie.id, title: movie.title, roomName: 'Phòng API 2', startAt: date + 'T13:00:00Z', endAt: date + 'T15:00:00Z' }
  const started = { ...future, id: '8', roomName: 'Phòng đã bắt đầu', startAt: new Date(Date.now() - 60000).toISOString() }
  await page.route(base + '/api/showtimes?**', route => {
   const params = new URL(route.request().url()).searchParams
   return route.fulfill({ json: params.get('date') === date ? [future, started] : [] })
  })
  await page.goto(base + '/showtimes?date=' + date)
  await page.getByText(future.roomName, { exact: true }).waitFor()
  if (process.env.CINEMA_SHOWTIME_QA_DIR) await page.screenshot({ path: process.env.CINEMA_SHOWTIME_QA_DIR + '/client.png', fullPage: true })
  const detailsRequested = page.waitForRequest(request => new URL(request.url()).searchParams.get('movieId') === movie.id)
  await page.getByRole('link', { name: movie.title, exact: true }).click()
  await detailsRequested
  await page.waitForURL('**/movies/' + movie.id + '?date=' + date + '#showtimes')
  await page.getByText(future.roomName, { exact: true }).waitFor()
  assert.equal(await page.getByText(started.roomName, { exact: true }).count(), 0)
  assert.equal(await page.locator('#showtimes a[href^="/booking"]').getAttribute('href'), '/booking?showtimeId=' + future.id)
  await page.locator('#showtimes').getByLabel('Ngày chiếu', { exact: true }).fill('2099-12-30')
  await page.getByText('Chưa có suất chiếu cho ngày này. Bạn có thể chọn ngày khác.', { exact: true }).waitFor()
 } finally { await context.close() }
})
