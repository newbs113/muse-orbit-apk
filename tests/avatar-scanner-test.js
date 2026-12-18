// Fixture test for AvatarSync.SCAN_JS: extracts the JS string from
// the Java source and runs it against fake DOMs mimicking Joe's
// muse.ai screenshots:
//  1) 2026-12-15: plain circular header avatar img next to the
//     name "Alpha", a large tall avatar-card img with "Tampilan
//     baru Alpha / Bagikan avatar" text inside a message, plus
//     decoy logo/attachment/MD-icon images. v5.2: the header
//     identity (tier 4, high) must outrank the history card
//     (tier 2, low — it may show a PREVIOUS avatar).
//  2) 2026-12-16 plush bug: the OLD beige plush avatar repeated
//     beside old chat-history messages (small round thumbnails,
//     agent name nearby, one with neutral container classes so
//     only the repeat-count rule can reject it), the current A2
//     header avatar, an MD icon decoy, and a low-res header-like
//     candidate (natural 96px: native MIN_AVATAR_PX=160 gate
//     must reject it, asserted via natW/natH).
const fs = require('fs');
const path = require('path');
const java = fs.readFileSync(path.join(__dirname, '..', 'src/com/musegalaxy/wrapper/AvatarSync.java'), 'utf8');
const start = java.indexOf('static final String SCAN_JS =');
const end = java.indexOf('";', java.indexOf('catch(e){return', start));
const expr = java.slice(java.indexOf('=', start) + 1, end + 1);
// Java string concatenation of literals -> JS expression of literals.
const SCAN_JS = eval(expr.replace(/\\"/g, '\\"'));

function el(opts) {
  const e = Object.assign({
    tagName: 'IMG', className: '', textContent: '', parentElement: null,
    naturalWidth: 0, naturalHeight: 0, src: '', currentSrc: '',
    _attrs: {}, _rect: {width:0,height:0,top:0,left:0,bottom:0,right:0},
    _radius: '0px',
    _containers: [],
    getAttribute(a){ return this._attrs[a] || null; },
    getBoundingClientRect(){ return this._rect; },
    closest(sel){
      const s = sel.toLowerCase();
      return this._containers.some(c => s.includes(c)) ? {} : null;
    },
  }, opts);
  e._rect.bottom = e._rect.top + e._rect.height;
  e._rect.right = e._rect.left + e._rect.width;
  return e;
}
function parent(text, child, containers) {
  const p = el({tagName:'DIV', textContent:text});
  child.parentElement = p;
  if (containers) child._containers = containers;
  return p;
}

const headerImg = el({src:'https://cdn.example/img-9f3.png', currentSrc:'https://cdn.example/img-9f3.png',
  naturalWidth:981, naturalHeight:2048, _radius:'50%',
  _rect:{width:64,height:64,top:120,left:380}});
parent('Alpha', headerImg);

const cardImg = el({src:'https://cdn.example/img-9f3-card.png', currentSrc:'https://cdn.example/img-9f3-card.png',
  naturalWidth:981, naturalHeight:2048, _radius:'24px',
  _rect:{width:520,height:560,top:300,left:40}});
parent('Tampilan baru Alpha Bagikan avatar baruku Bagikan avatar', cardImg, ['message']);

const logo = el({src:'https://cdn.example/logo.png', _attrs:{alt:'logo'},
  naturalWidth:200, naturalHeight:200, _rect:{width:40,height:40,top:20,left:20}});
const attach = el({src:'https://cdn.example/photo.jpg', _attrs:{alt:'attachment screenshot'},
  naturalWidth:1200, naturalHeight:800, _rect:{width:400,height:267,top:900,left:40}});

const mdIcon = el({src:'https://cdn.example/file-icon-md.png', currentSrc:'https://cdn.example/file-icon-md.png',
  _attrs:{alt:'brief-untuk-omega.md'}, className:'attachment-icon',
  naturalWidth:512, naturalHeight:640, _radius:'32px',
  _rect:{width:300,height:375,top:500,left:40}});
parent('brief-untuk-omega.md Lampiran Unduh', mdIcon, ['attachment','message']);

// Same MD icon with neutral metadata: nearby filename text +
// attachment container + tall shape must still reject it.
const mdIcon2 = el({src:'https://cdn.example/img-77aa.png', currentSrc:'https://cdn.example/img-77aa.png',
  naturalWidth:512, naturalHeight:640, _radius:'32px',
  _rect:{width:300,height:375,top:950,left:40}});
parent('brief-untuk-omega.md 12 KB', mdIcon2, ['attachment','message']);

const tallPhoto = el({src:'https://cdn.example/chat-photo.jpg', currentSrc:'https://cdn.example/chat-photo.jpg',
  naturalWidth:800, naturalHeight:1400, _radius:'16px',
  _rect:{width:320,height:560,top:1400,left:40}});
parent('Alpha mengirim foto', tallPhoto, ['message']);

const imgs = [headerImg, cardImg, logo, attach, mdIcon, mdIcon2, tallPhoto];
global.window = global;
global.innerWidth = 900; global.innerHeight = 2000;
let currentImgs = imgs;
global.document = {
  querySelectorAll(sel){
    if (sel === 'img') return currentImgs;
    return [];
  },
  createElement(){ throw new Error('no canvas in fixture'); },
};
global.getComputedStyle = (e) => ({
  borderTopLeftRadius: e._radius || '0px', display:'block',
  visibility:'visible', opacity:'1', backgroundImage:'none',
});
global.fetch = () => Promise.reject(new Error('offline fixture'));

const out = JSON.parse(eval(SCAN_JS));
console.log(JSON.stringify(out, null, 1));
const urls = out.map(c => c.url);
let fail = 0;
function check(name, cond){ console.log((cond?'PASS':'FAIL')+' '+name); if(!cond) fail++; }
check('header circular avatar captured', urls.includes('https://cdn.example/img-9f3.png'));
check('tall avatar card captured', urls.includes('https://cdn.example/img-9f3-card.png'));
check('logo rejected', !urls.includes('https://cdn.example/logo.png'));
check('attachment rejected', !urls.includes('https://cdn.example/photo.jpg'));
check('MD file icon rejected', !urls.includes('https://cdn.example/file-icon-md.png'));
check('neutral MD icon in attachment rejected', !urls.includes('https://cdn.example/img-77aa.png'));
check('tall chat photo without avatar keywords rejected', !urls.includes('https://cdn.example/chat-photo.jpg'));
const byUrl = Object.fromEntries(out.map(c => [c.url, c]));
check('header avatar is high confidence', byUrl['https://cdn.example/img-9f3.png']?.conf === 'high');
check('history avatar card is low confidence (may be previous avatar)',
  byUrl['https://cdn.example/img-9f3-card.png']?.conf === 'low');
check('header identity outranks history card', out[0].url === 'https://cdn.example/img-9f3.png');
check('candidates sorted by tier/score desc',
  out.every((c,i)=>i===0||out[i-1].tier>c.tier||(out[i-1].tier===c.tier&&out[i-1].score>=c.score)));

// --- Scenario 2: 2026-12-16 plush bug ---
function plush(top, containers) {
  const im = el({src:'https://cdn.example/plush-old.png', currentSrc:'https://cdn.example/plush-old.png',
    naturalWidth:96, naturalHeight:96, _radius:'50%',
    _rect:{width:36,height:36,top:top,left:24}});
  parent('Alpha', im, containers);
  return im;
}
const plush1 = plush(420, ['message']);
const plush2 = plush(760, ['message']);
const plush3 = plush(1100, []); // neutral classes: repeat rule only
const a2Header = el({src:'https://cdn.example/a2-current.png', currentSrc:'https://cdn.example/a2-current.png',
  naturalWidth:981, naturalHeight:2048, _radius:'50%',
  _rect:{width:64,height:64,top:110,left:380}});
parent('Alpha', a2Header);
const mdIcon3 = el({src:'https://cdn.example/file-icon-md2.png', currentSrc:'https://cdn.example/file-icon-md2.png',
  _attrs:{alt:'brief.md'}, className:'attachment-icon',
  naturalWidth:512, naturalHeight:640, _radius:'32px',
  _rect:{width:300,height:375,top:1400,left:40}});
parent('brief.md Lampiran Unduh', mdIcon3, ['attachment','message']);
// Low-res header-like candidate: identity context is right but the
// natural image is a 96px thumbnail; scanner reports natW/natH and
// the native gate (MIN_AVATAR_PX = 160) rejects it.
const lowRes = el({src:'https://cdn.example/a2-thumb.png', currentSrc:'https://cdn.example/a2-thumb.png',
  naturalWidth:96, naturalHeight:96, _radius:'50%',
  _rect:{width:48,height:48,top:110,left:300}});
parent('Alpha', lowRes);

currentImgs = [plush1, plush2, plush3, a2Header, mdIcon3, lowRes];
const out2 = JSON.parse(eval(SCAN_JS));
console.log(JSON.stringify(out2, null, 1));
const urls2 = out2.map(c => c.url);
const byUrl2 = Object.fromEntries(out2.map(c => [c.url, c]));
check('old plush history avatar rejected', !urls2.includes('https://cdn.example/plush-old.png'));
check('current A2 header avatar picked first', out2[0]?.url === 'https://cdn.example/a2-current.png');
check('A2 header is high confidence tier 4',
  byUrl2['https://cdn.example/a2-current.png']?.conf === 'high' &&
  byUrl2['https://cdn.example/a2-current.png']?.tier === 4);
check('MD icon decoy rejected (scenario 2)', !urls2.includes('https://cdn.example/file-icon-md2.png'));
check('low-res candidate carries natural size for native gate',
  byUrl2['https://cdn.example/a2-thumb.png']?.natW === 96 &&
  byUrl2['https://cdn.example/a2-thumb.png']?.natH === 96);
check('low-res candidate below MIN_AVATAR_PX=160 (native rejects)',
  (byUrl2['https://cdn.example/a2-thumb.png']?.natW ?? 999) < 160);
check('no low-confidence candidate outranks A2 header',
  out2.every((c,i)=>i===0||c.tier<=out2[0].tier));
process.exit(fail ? 1 : 0);
