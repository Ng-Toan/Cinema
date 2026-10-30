// Invoked only by AccountBrowserIntegrationTests against its ephemeral backend and isolated SQL DB.
import { spawn } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { createInterface } from 'node:readline'
import { chromium } from 'playwright'
const base='http://127.0.0.1:4222',backend=process.env.CINEMA_E2E_BACKEND,email=process.env.CINEMA_E2E_EMAIL
if(!backend?.match(/^http:\/\/127\.0\.0\.1:\d+$/)||!email?.endsWith('@example.test'))throw new Error('Isolated browser test configuration required')
const server=spawn(process.execPath,['--preserve-symlinks','scripts/vite.mjs','dev','--host','127.0.0.1','--port','4222','--strictPort'],{stdio:'ignore',env:{...process.env,VITE_CINEMA_AUTH_SOURCE:'api',VITE_API_BASE_URL:backend,CINEMA_VITE_CACHE_DIR:'node_modules/.tmp/profile-e2e-4222'}})
let browser
try{
  for(let i=0;i<150;i++){try{if((await fetch(base)).ok)break}catch{/* starting */}await delay(100)}
  browser=await chromium.launch({headless:true});const page=await browser.newPage()
  await page.goto(base+'/login');await page.getByLabel('Email',{exact:true}).fill(email);await page.getByLabel('Mật khẩu',{exact:true}).fill('Browser test 123');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await page.waitForURL(base+'/')
  await page.goto(base+'/account');await page.getByLabel('Họ và tên',{exact:true}).fill('Tên Kiểm Thử');await page.getByRole('button',{name:'Lưu thay đổi',exact:true}).click();await page.getByText('Đã lưu thông tin cá nhân.',{exact:true}).waitFor()
  await page.reload();await page.getByRole('heading',{name:'Tên Kiểm Thử',exact:true}).waitFor()
  await page.getByRole('tab',{name:'Bảo mật',exact:true}).click();await page.getByLabel('Mật khẩu hiện tại',{exact:true}).fill('Browser test 123');await page.getByLabel('Mật khẩu mới',{exact:true}).fill('Browser next 123');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('Browser next 123');await page.getByRole('button',{name:'Đổi mật khẩu',exact:true}).click();await page.getByText('Đã đổi mật khẩu.',{exact:true}).waitFor();if(new URL(page.url()).pathname!=='/account')throw new Error('Password change left profile');await Promise.all([page.waitForResponse(r=>new URL(r.url()).pathname==='/api/auth/logout'&&r.status()===204),page.getByRole('button',{name:'Đăng xuất',exact:true}).click()])
  await page.goto(base+'/forgot-password');await page.getByLabel('Email',{exact:true}).fill(email);await page.getByRole('button',{name:'Gửi mã',exact:true}).click();await page.getByLabel('Mã OTP',{exact:true}).waitFor()
  const input=createInterface({input:process.stdin});const code=await new Promise(resolve=>input.once('line',resolve));input.close();if(!/^[0-9]{6}$/.test(code))throw new Error('Fake adapter did not return a valid test code')
  await page.getByLabel('Mã OTP',{exact:true}).fill(code);await page.getByRole('button',{name:'Xác minh mã',exact:true}).click();await page.getByLabel('Mật khẩu mới',{exact:true}).fill('Browser reset 123');await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('Browser reset 123');await page.getByRole('button',{name:'Đặt lại mật khẩu',exact:true}).click();await page.getByRole('heading',{name:'Đã đặt lại mật khẩu',exact:true}).waitFor()
  await page.getByRole('link',{name:'Trở lại đăng nhập',exact:true}).click();await page.getByLabel('Mật khẩu',{exact:true}).fill('Browser reset 123');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await page.waitForURL(base+'/');await page.getByRole('link',{name:'Tài khoản của Tên Kiểm Thử',exact:true}).waitFor()
  process.stdout.write('Browser + real backend + isolated SQL profile/password/reset completed\n')
}catch{process.stderr.write('Browser integration failed; no credentials or browser request dumps collected\n');process.exitCode=1}
finally{await browser?.close();server.kill()}
