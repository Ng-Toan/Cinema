// Invoked by AdminAccountsBrowserTests; credentials belong only to its isolated test database.
import {spawn} from 'node:child_process'
import {setTimeout as delay} from 'node:timers/promises'
import {join,isAbsolute} from 'node:path'
import {chromium} from 'playwright'
const base='http://127.0.0.1:4235',backend=process.env.CINEMA_E2E_BACKEND,admin=process.env.CINEMA_E2E_ADMIN,customer=process.env.CINEMA_E2E_CUSTOMER,qa=process.env.CINEMA_ADMIN_QA_DIR
if(!backend?.match(/^http:\/\/127\.0\.0\.1:\d+$/)||![admin,customer].every(e=>e?.endsWith('@example.test')))throw new Error('Isolated test configuration required')
if(qa&&(!isAbsolute(qa)||qa.startsWith(process.cwd())))throw new Error('QA files must be outside repository')
const server=spawn(process.execPath,['--preserve-symlinks','scripts/vite.mjs','dev','--host','127.0.0.1','--port','4235','--strictPort'],{stdio:'ignore',env:{...process.env,VITE_CINEMA_AUTH_SOURCE:'api',VITE_CINEMA_ADMIN_DATA_SOURCE:'mock',VITE_CINEMA_ADMIN_ACCOUNT_SOURCE:'api',VITE_API_BASE_URL:backend,CINEMA_VITE_CACHE_DIR:'node_modules/.tmp/admin-e2e-4235'}})
let browser,stage='start'
try{
 for(let i=0;i<150;i++){try{if((await fetch(base)).ok)break}catch{/* starting */}await delay(100)}
 browser=await chromium.launch({headless:true});const ac=await browser.newContext({viewport:{width:1440,height:1000},reducedMotion:'reduce'}),cc=await browser.newContext(),page=await ac.newPage(),client=await cc.newPage(),errors=[]
 page.on('pageerror',e=>errors.push(e.name));client.on('pageerror',e=>errors.push(e.name))
 for(const tab of [page,client])tab.on('console',m=>{if(m.type()==='error'&&!m.text().includes('status of 401'))errors.push('console-error')})
 await ac.addCookies([{name:'XSRF-TOKEN',value:'legacy-csrf-test',domain:'127.0.0.1',path:'/api/auth',httpOnly:true,secure:false,sameSite:'Strict'}])
 async function login(page,email){await page.goto(base+'/login');await page.getByLabel('Email',{exact:true}).fill(email);await page.getByLabel('Mật khẩu',{exact:true}).fill('Browser test 123');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click()}
 stage='login';await login(client,customer);await client.waitForURL(base+'/');await login(page,admin);await page.waitForURL(base+'/admin');await page.goto(base+'/admin/accounts')
 stage='list';if((await ac.cookies()).some(c=>c.name==='XSRF-TOKEN'&&c.path==='/api/auth'))throw new Error('Legacy CSRF cookie not removed');await page.getByRole('textbox',{name:'Tìm trong danh sách'}).fill(customer);await page.getByText('1 tài khoản',{exact:true}).first().waitFor();if(qa)await page.screenshot({path:join(qa,'admin-accounts-list-desktop.png'),fullPage:true});await page.getByRole('button',{name:'Xem chi tiết Khách QA',exact:true}).click();await page.getByRole('button',{name:'Khóa tài khoản',exact:true}).waitFor()
 if(qa)await page.screenshot({path:join(qa,'admin-accounts-desktop.png'),fullPage:true})
 stage='lock';await page.getByRole('button',{name:'Khóa tài khoản',exact:true}).click();await page.getByLabel('Lý do',{exact:true}).fill('Kiểm thử khóa tài khoản trên DB cô lập');await page.getByRole('button',{name:'Xác nhận khóa',exact:true}).click();await page.getByRole('button',{name:'Mở khóa tài khoản',exact:true}).waitFor()
 stage='customer-invalid';const status=await client.evaluate(async backend=>{const session=await import('/src/features/auth/realSession.ts');return (await fetch(backend+'/api/auth/me',{headers:{Authorization:'Bearer '+session.getAccessToken()}})).status},backend);if(status!==401)throw new Error('Old JWT remained valid')
 await client.goto(base+'/account');await client.getByRole('button',{name:'Đăng nhập',exact:true}).waitFor()
 stage='unlock';await page.getByRole('button',{name:'Mở khóa tài khoản',exact:true}).click();await page.getByLabel('Lý do',{exact:true}).fill('Kiểm thử mở khóa, yêu cầu đăng nhập mới');await page.getByRole('button',{name:'Xác nhận mở khóa',exact:true}).click();await page.getByRole('button',{name:'Khóa tài khoản',exact:true}).waitFor()
 stage='new-login';await client.reload();await client.getByRole('button',{name:'Đăng nhập',exact:true}).waitFor();await login(client,customer);await client.waitForURL(base+'/')
 stage='mobile';await page.setViewportSize({width:390,height:844});if(qa)await page.screenshot({path:join(qa,'admin-accounts-mobile.png'),fullPage:true});if(!await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1))throw new Error('Mobile overflow')
 for(let i=0;i<10;i++){await page.keyboard.press('Tab');if(!await page.evaluate(()=>!!document.activeElement.closest('dialog')))throw new Error('Focus escaped dialog')}
 await page.keyboard.press('Escape');await page.locator('dialog.sheet').waitFor({state:'hidden'});if(qa)await page.screenshot({path:join(qa,'admin-accounts-list-mobile.png'),fullPage:true});if(errors.length)throw new Error('Browser exception')
 process.stdout.write('Admin list/detail/lock/unlock and Customer old-session/new-login QA completed\n')
}catch{process.stderr.write('Admin browser failed at stage '+stage+'; no request/credential dumps collected\n');process.exitCode=1}
finally{await browser?.close();server.kill()}
