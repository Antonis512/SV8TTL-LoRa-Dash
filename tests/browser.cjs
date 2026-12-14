// Shared Chromium launch options for the browser tests.
// Order: CHROME_PATH if set, then installed Google Chrome on Windows,
// otherwise Playwright's own Chromium (npx playwright install chromium).
const fs=require('node:fs');
const WINDOWS_CHROME='C:/Program Files/Google/Chrome/Application/chrome.exe';
function chromeOptions(){
 if(process.env.CHROME_PATH)return {executablePath:process.env.CHROME_PATH};
 if(process.platform==='win32'&&fs.existsSync(WINDOWS_CHROME))return {executablePath:WINDOWS_CHROME};
 return {};
}
module.exports={chromeOptions};
