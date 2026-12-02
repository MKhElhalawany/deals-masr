// Reads SHEIN's page for لُقطة (never changes it). Shared by both in-app browsers.
// __dmRead(): product / price / chosen options as JSON text.  __dmPick(): presses SHEIN's «انقر للشراء» or shows the sizes.
function __dmRead0(){
return (function(){
  var D=document;
  if(!window.__dmL&&window.DMCAM){window.__dmL=1;D.addEventListener('click',function(e){var t=e.target;
    for(var i=0;i<6&&t&&t.getAttribute;i++,t=t.parentElement){var c=String((t.className&&t.className.baseVal!==undefined)?t.className.baseVal:(t.className||''));
      var tx=(t.textContent||'').trim();
      if(tx.length<40&&/(أضف إلى|أضف الى|اضف الى|اضف إلى|Add to (Bag|Cart))/i.test(tx)&&window.__dmReady){e.preventDefault();e.stopPropagation();DMCAM.add();return;}}},true);}
  function n(s){return String(s).replace(/[٠-٩]/g,function(d){return '٠١٢٣٤٥٦٧٨٩'.indexOf(d)}).replace(/٫/g,'.').replace(/,/g,'');}
  function vis(e){var r=e.getBoundingClientRect();return r.width>40&&r.height>60&&r.bottom>0&&r.top<innerHeight;}
  var u=location.href, PR='[class*="price"],[class*="Price"]';
  // SHEIN's own option drawer ("انقر للشراء", choose size) when it is open on screen
  var root=null, ds=D.querySelectorAll('[class*="drawer"],[class*="Drawer"],[class*="popup"],[class*="Popup"],[class*="quick-add"],[class*="quickAdd"],[class*="QuickAdd"],[role="dialog"]');
  for(var i=ds.length-1;i>=0;i--){var d=ds[i];if(d.textContent.length<8000&&vis(d)&&d.querySelector(PR)&&/\d/.test(d.textContent)){root=d;break;}}
  var m=u.match(/-p-(\d{5,})/)||u.match(/goods_id=(\d{5,})/)||u.match(/\/goods\/(\d{5,})/), href=u;
  if(root){var a=root.querySelector('a[href*="-p-"]');if(a){var mm=a.href.match(/-p-(\d{5,})/);if(mm){m=mm;href=a.href;}}}
  if(!m){
    window.__dmReady=false;
    // whole bag (shared cart): SHEIN's "retail price" total — never on search / list pages
    if(!/pdsearch|-c-\d|-sc-\d|imgsearch|daily-new|\/(ar\/?)?$/.test(u.split('?')[0])){var bt=(D.body&&D.body.textContent)||'';
      var bm=bt.match(/(سعر التجزئة|Retail Price)[^\d٠-٩]{0,20}([\d٠-٩][\d٠-٩.,٫]*)/);
      if(bm)return JSON.stringify({page:'product',bag:true,gid:'bag',url:u.split('#')[0],title:'باج شي إن',image:'',retail:parseFloat(n(bm[2])),egp:/(EGP|ج\.?\s?م)/.test(bt.slice(0,3000)),cur:bm[0],qty:1});}
    var p0=D.querySelector(PR), its=D.querySelectorAll('a[href*="-p-"],[data-goods-id],[class*="product-card"],[class*="goods-item"]').length, api='';
    if(!its&&window.performance){api=performance.getEntriesByType('resource').filter(function(e){return /fetch|xmlhttp/.test(e.initiatorType)}).slice(-10)
      .map(function(e){return e.name.split('?')[0].replace(/^https:\/\//,'').slice(-55)+':'+(e.responseStatus||0)}).join(' | ');}
    return JSON.stringify({page:'list',cur:p0?p0.textContent.slice(0,30):'',items:its,url:u,len:((D.body&&D.body.textContent)||'').length,api:api});
  }
  var R=root||D, gid=m[1], retail=null, cur='';
  // the product's price block = the first price there; its HIGHEST amount is the regular price (not sale / coupon)
  var pe=Array.prototype.find.call(R.querySelectorAll(PR),function(e){return /\d/.test(e.textContent)&&e.textContent.length<120;});
  if(pe){var box=pe;for(var k=0;k<4&&box.parentElement&&box.parentElement.textContent.length<220;k++)box=box.parentElement;
    cur=box.textContent;var txt=n(cur).replace(/\d+(\.\d+)?\s*%/g,' ').replace(/\d+(\.\d+)?\s*[kK+]/g,' ');
    var nums=(txt.match(/\d+(?:\.\d+)?/g)||[]).map(parseFloat).filter(function(v){return v>=1&&v<100000;});
    if(nums.length)retail=Math.max.apply(null,nums);}
  if(!retail&&window.__dmGid!==gid){window.__dmGid=gid;var html=D.documentElement.innerHTML, j=html.indexOf('"goods_id":"'+gid+'"'); if(j<0)j=html.indexOf('"goods_id":'+gid);
    if(j>=0){var seg=html.slice(j,j+20000), r=seg.match(/"retailPrice"\s*:\s*\{[^{}]*?"amount"\s*:\s*"?([\d.]+)"?[^{}]*?\}/);
      if(r){retail=parseFloat(r[1]);var sy=r[0].match(/"amountWithSymbol"\s*:\s*"([^"]*)"/);if(sy)cur=sy[1];}}}
  var startsFrom=/(تبدأ من|يبدأ من|ابتداء|From|Starting)/i.test(cur);
  var opts=R.querySelectorAll('[class*="size-radio"],[class*="sku-item"],[class*="attr-item"],[class*="saleAttr"] [class*="item"],[class*="sale-attr"] li,[class*="product-intro__size"] [class*="radio"],[class*="size-item"],[class*="color-radio"],[class*="color-item"],[class*="goods-color"] [class*="item"],[class*="main-sale-attr"] [class*="item"]');
  // drop wrappers that contain another option (keep the innermost clickable option)
  opts=Array.prototype.filter.call(opts,function(o){return !Array.prototype.some.call(opts,function(x){return x!==o&&o.contains(x);});});
  function cls(e){return e?String((e.className&&e.className.baseVal!==undefined)?e.className.baseVal:(e.className||'')):'';}
  // the "selected" mark can sit on the option, its wrapper or a child (SHEIN changes this often)
  function isSel(o){return /(^|[\s_-])(active|selected|checked|current)([\s_-]|$)/i.test(cls(o)+' '+cls(o.parentElement))||o.getAttribute('aria-checked')==='true'||
    o.getAttribute('aria-selected')==='true'||!!o.querySelector('[class*="active"],[class*="selected"],[aria-checked="true"]');}
  // each choice group (size, colour, type…) separately: a group with 2+ options and none chosen still changes the price
  var groups=[],gItems=[],missing=[];
  Array.prototype.forEach.call(opts,function(o){var g=o.parentElement,inside=[];
    for(var k=0;k<6&&g;k++,g=g.parentElement){inside=Array.prototype.filter.call(opts,function(x){return g.contains(x);});if(inside.length>=2)break;}
    if(g&&inside.length>=2&&groups.indexOf(g)<0){groups.push(g);gItems.push(inside);}});
  // a group inside another group: keep the inner ones only
  for(var gi=groups.length-1;gi>=0;gi--){if(groups.some(function(h,hi){return hi!==gi&&groups[gi].contains(h);})){groups.splice(gi,1);gItems.splice(gi,1);}}
  groups.forEach(function(g,gx){var its=gItems[gx].filter(function(c){return c.getBoundingClientRect().width>0;});
    if(its.length<2||its.some(isSel))return;
    var lab='',x=g;for(var k=0;k<3&&x&&!lab;k++,x=x.parentElement){var t=(x.textContent||'').slice(0,200);
      if(/مقاس|المقاس|Size/i.test(t))lab='المقاس';else if(/لون|اللون|Colou?r/i.test(t))lab='اللون';}
    lab=lab||'النوع';if(missing.indexOf(lab)<0)missing.push(lab);});
  var picked1=missing.length===0&&Array.prototype.some.call(opts,isSel);
  var gOut=[],gEls=[];
  groups.forEach(function(g,gx){var its=gItems[gx].filter(function(c){return c.getBoundingClientRect().width>0;});
    if(its.length<1)return;
    var lab='',x=g;for(var k=0;k<3&&x&&!lab;k++,x=x.parentElement){var t=(x.textContent||'').slice(0,200);
      if(/مقاس|المقاس|Size/i.test(t))lab='المقاس';else if(/لون|اللون|Colou?r/i.test(t))lab='اللون';}
    gEls.push(its.slice(0,40));
    gOut.push({label:lab||'النوع',sel:its.findIndex(isSel),options:its.slice(0,40).map(function(o){var im=o.querySelector('img');
      return ((o.textContent||'').trim()||(im&&(im.alt||im.title))||o.getAttribute('aria-label')||o.title||'').replace(/\s+/g,' ').slice(0,30);})});});
  window.__dmGroups=gEls;
  // "انقر للشراء" (click to buy) button on the page and no drawer open yet → the type must be chosen there first
  var ctb=false;
  if(!root){ctb=Array.prototype.some.call(D.querySelectorAll('button,[role="button"],[class*="btn"],[class*="Btn"]'),function(e){var t=(e.textContent||'').trim();
    return t.length<30&&/(انقر للشراء|اضغط للشراء|Click to buy|Tap to buy|اختر الخيارات|Select options)/i.test(t)&&e.getBoundingClientRect().width>0;});}
  var mustPick=missing.length>0||ctb||(opts.length>1&&!Array.prototype.some.call(opts,isSel));
  if(ctb&&missing.indexOf('النوع')<0)missing.push('النوع');
  var egp=/(EGP|ج\.?\s?م|جنيه|E£)/i.test(cur);
  function picked(re){var el=Array.prototype.find.call(R.querySelectorAll('[class*="active"],[class*="selected"],[aria-checked="true"],[aria-selected="true"]'),
    function(e){return re.test(String(e.className||''))||re.test(String((e.parentElement&&e.parentElement.className)||''))});
    if(!el)return '';var im=el.querySelector('img');return ((im&&(im.alt||im.title))||el.getAttribute('aria-label')||el.title||el.textContent||'').trim().slice(0,40);}
  var sizeBox=Array.prototype.find.call(R.querySelectorAll('[class*="size"]'),function(e){return e.children.length>2&&e.textContent.length<400&&/(^|\s)(XXS|XS|S|M|L|XL|XXL|\d{2})(\s|$)/.test(e.textContent);});
  var size=picked(/size/i), color=picked(/colou?r/i);
  var q=1, qi=R.querySelector('[class*="quantity"] input,[class*="Quantity"] input,[class*="qty"] input,input[type="number"]');
  if(qi){var qv=parseInt(n(qi.value),10);if(qv>0&&qv<100)q=qv;}
  else{var qe=Array.prototype.find.call(R.querySelectorAll('[class*="quantity"],[class*="Quantity"],[class*="qty"],[class*="stepper"],[class*="count-num"]'),function(e){return /^\s*[\d٠-٩]{1,2}\s*$/.test(e.textContent)});
    if(qe){var qv2=parseInt(n(qe.textContent),10);if(qv2>0&&qv2<100)q=qv2;}}
  // options are on the page but nothing chosen yet (also when SHEIN's classes didn't tell us which one is selected)
  var need=mustPick||(!!sizeBox&&!size)||startsFrom||(opts.length>0&&!size&&!color);
  window.__dmReady=!!retail;   // SHEIN's own "add to bag" always opens our choice sheet
  var t=(root&&((root.querySelector('[class*="name"],[class*="title"]')||{}).textContent))||(D.querySelector('h1')||{}).textContent||(D.querySelector('meta[property="og:title"]')||{}).content||'';
  var img=(root&&((root.querySelector('img')||{}).src))||(D.querySelector('meta[property="og:image"]')||{}).content||'';
  return JSON.stringify({page:'product',cur:String(cur).slice(0,30),gid:gid,url:href.split('#')[0],title:String(t).trim().slice(0,200),image:img,retail:retail,egp:egp,
    size:size,color:color,needSize:need,ctb:ctb,drawer:!!root,qty:q,missing:missing,hasOpts:(opts.length>0||!!sizeBox),groups:gOut});
})();
}
function __dmPick(){
return (function(){var c=Array.prototype.filter.call(document.querySelectorAll('button,[role="button"],a,div,span'),function(e){var t=(e.textContent||'').trim();
  return t.length<30&&/(انقر للشراء|اضغط للشراء|Click to buy|Tap to buy|اختر الخيارات|Select options)/i.test(t)&&e.getBoundingClientRect().width>0;});
 var b=c.find(function(e){return e.tagName==='BUTTON'})||c[c.length-1];if(b){b.click();return 'ctb';}
 var s=document.querySelector('[class*="size-radio"],[class*="sku-item"],[class*="attr-item"],[class*="saleAttr"],[class*="sale-attr"],[class*="product-intro__size"],[class*="size-item"]');
 if(s){s.scrollIntoView({block:'center',behavior:'smooth'});return 'scroll';}return 'none';})();
}

// + answers SHEIN's cookie notice once with «رفض الكل» (only the cookies the site needs — the privacy-safe choice)
// + tells the app when SHEIN shows its "are you human" check, so the app can explain it (the customer answers it)
function __dmRead(){
  var D=document, cap=false;
  try{
    if(!window.__dmCk){
      var ot=D.getElementById('onetrust-reject-all-handler');if(ot&&ot.getBoundingClientRect().width>0){window.__dmCk=1;ot.click();}
      var b=window.__dmCk?null:Array.prototype.find.call(D.querySelectorAll('button,[role="button"],a'),function(e){
        return /^(رفض الكل|Reject All)$/i.test((e.textContent||'').trim())&&e.getBoundingClientRect().width>0;});
      if(b){var x=b;for(var i=0;i<6&&x;i++,x=x.parentElement){if(/ملفات تعريف الارتباط|cookie/i.test(x.textContent||'')){window.__dmCk=1;b.click();break;}}}
    }
    var c=D.querySelector('iframe[src*="captcha"],[class*="captcha"],[id*="captcha"],[class*="geetest"],[class*="verify-slider"]');
    if(c&&c.getBoundingClientRect().width>0)cap=true;
    if(!cap)cap=Array.prototype.some.call(D.querySelectorAll('[role="dialog"],[class*="dialog"],[class*="modal"],[class*="popup"]'),function(e){
      var t=e.textContent||'';return t.length<2000&&/أنا إنسان|التحقق من أنك إنسان|I.?m (a )?human|verify you are human/i.test(t)&&e.getBoundingClientRect().width>0;});
  }catch(e){}
  var j={};try{j=JSON.parse(__dmRead0());}catch(e){}
  j.cap=cap;return JSON.stringify(j);
}

/** The cookie notice only (cheap) — run very often right after a page opens so the customer barely sees it. */
function __dmCookies(){ try{ __dmRead(); }catch(e){} }

/** Select option [o] of choice group [g] on SHEIN's page (what the customer picked in our app). */
function __dmChoose(g,o){ try{ var e=window.__dmGroups&&window.__dmGroups[g]&&window.__dmGroups[g][o]; if(e){ e.click(); return 'ok'; } }catch(x){} return 'none'; }
