// Generate the public preview from the same assets served by Spring.
const fs = require('node:fs');
const source = 'src/main/resources/static/';
fs.mkdirSync('docs', {recursive: true});
for (const file of ['style.css', 'film-1.svg', 'film-2.svg', 'film-3.svg']) {
  fs.copyFileSync(source + file, 'docs/' + file);
}
const html = fs.readFileSync(source + 'index.html', 'utf8')
  .replace('href="/style.css"', 'href="style.css"')
  .replace('src="/app.js"', 'src="demo.js"></script>\n  <script defer src="app.js"')
  .replace('Calgary &nbsp; / &nbsp; Demo cinema', 'Calgary · Browser demo')
  .replace('Demo only. No payment or personal details required.',
    'Browser simulation · Refresh to reset.<br><a href="https://github.com/MehdiMarzban-eng/cinema-booking" style="color:var(--gold)">Spring Boot &amp; PostgreSQL source ↗</a>');
fs.writeFileSync('docs/index.html', html);
const js = fs.readFileSync(source + 'app.js', 'utf8')
  .replace("art.src = '/film-", "art.src = 'film-")
  .replace(/async function api\([\s\S]*?\n\}/, 'const api = demoApi;');
if (!js.includes('const api = demoApi;') || js.includes('fetch(') || !html.includes('src="demo.js"')) {
  throw Error('Check the Pages adapter after changing the UI.');
}
fs.writeFileSync('docs/app.js', js);
