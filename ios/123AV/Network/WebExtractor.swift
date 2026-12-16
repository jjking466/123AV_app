import Foundation
import WebKit

/// 隐藏 WKWebView 提取：直连被 Cloudflare 拦截的站（MissAV/JavDB/Jable 等）
/// 在 WebView 内过验证后注入 JS 提取 DOM，与安卓隐藏 WebView 方案一致。
/// 提取失败由上层回退网页版。
@MainActor
final class WebExtractor: NSObject, WKNavigationDelegate {
    static let shared = WebExtractor()

    private var webView: WKWebView?
    private var busy = false

    private func makeWebView() -> WKWebView {
        if let webView = webView { return webView }
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        let view = WKWebView(
            frame: CGRect(x: 0, y: 0, width: 360, height: 640), configuration: config)
        // 不设 customUserAgent：WKWebView 默认即真机 Safari UA，与 Safari 测试一致。
        view.navigationDelegate = self
        webView = view
        return view
    }

    /// 加载 URL 并轮询执行 JS，直到条数稳定或超时（30s）。
    /// 返回 JS 返回的 JSON 字符串。
    func extract(url: String, js: String, stableCount: Bool = true) async -> String? {
        // 串行化：同一时间只跑一个提取，避免互相抢 WebView
        while busy {
            try? await Task.sleep(nanoseconds: 300_000_000)
        }
        busy = true
        defer { busy = false }

        let view = makeWebView()
        guard let target = URL(string: url.replacingOccurrences(of: " ", with: "%20")) else {
            return nil
        }
        AppLog.debug("WebView", "提取加载 \(url)")
        view.load(URLRequest(url: target))

        let start = Date()
        let deadline = start.addingTimeInterval(30)
        var best: String?
        var bestCount = -1
        var lastCount = -1
        var stablePolls = 0
        var reloaded = false

        while Date() < deadline {
            try? await Task.sleep(nanoseconds: 700_000_000)
            // 年龄门/进入按钮自动点击 + 分步滚动触发懒加载
            _ = try? await view.evaluateJavaScript("""
            (function(){var bs=document.querySelectorAll(
            'input[type=submit],input[type=button],button,a');
            for(var i=0;i<bs.length;i++){var t=((bs[i].innerText||bs[i].value||'')+'').trim();
            if(t.length<=30&&/^(我已满18|已满18|进入网站|進入網站|进入|進入|同意|enter|i am over|yes|agree)/i.test(t)){bs[i].click();break;}}
            window.scrollBy(0,window.innerHeight);return 'ok';})()
            """)
            guard let raw = try? await view.evaluateJavaScript(js),
                  let json = raw as? String, !json.isEmpty,
                  let data = json.data(using: .utf8),
                  let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
            else { continue }

            let count = (obj["items"] as? [Any])?.count
                ?? ((obj["streams"] as? [Any])?.count ?? 0)
            if count > bestCount {
                bestCount = count
                best = json
            }
            if !stableCount {
                if count > 0 || (obj["title"] as? String)?.isEmpty == false {
                    return json
                }
                continue
            }
            if count == lastCount && count > 0 { stablePolls += 1 } else { stablePolls = 0 }
            lastCount = count
            let elapsed = Date().timeIntervalSince(start)
            let accept = (count >= 20 && stablePolls >= 1 && elapsed >= 1.2)
                || (count >= 24 && stablePolls >= 1 && elapsed >= 1.4)
                || (count >= 12 && stablePolls >= 2 && elapsed >= 2.5)
                || (count >= 4 && stablePolls >= 2 && elapsed > 12)
            if accept { return best ?? json }
            let title = (obj["title"] as? String) ?? ""
            if title.lowercased().contains("moment"), !reloaded, elapsed > 15, count == 0 {
                reloaded = true
                view.load(URLRequest(url: target))
            }
        }
        if bestCount >= 1 {
            AppLog.info("WebView", "提取成功 \(url) 条数=\(bestCount)")
            return best
        }
        AppLog.error("WebView", "提取超时/为空 \(url) 页面标题=\(view.title ?? "-") 当前URL=\(view.url?.absoluteString ?? "-")")
        return nil
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        AppLog.error("WebView", webView.url?.absoluteString ?? "导航", error)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!,
                 withError error: Error) {
        AppLog.error("WebView", webView.url?.absoluteString ?? "导航", error)
    }
}

/// WebView 提取 JS（与安卓 JAVDB_LIST_JS / genericListJs / JAVDB_DETAIL_JS 对齐）。
enum WebExtractJS {
    static func listJS(config: ExtSiteConfig) -> String {
        if config.kind == .javdb { return javdbList }
        // aplovesoon/hohoj/helloav 配置无 linkRegex，按其详情链接结构补正则，
        // 否则直连失败切 WebView 时提取不到任何条目。
        let rawPattern: String
        switch config.kind {
        case .aplovesoon: rawPattern = "/videos/(\\d+)"
        case .hohoj: rawPattern = "/video\\?id=(\\d+)"
        case .helloav: rawPattern = "/av/(\\d+)"
        default: rawPattern = config.linkRegex
        }
        // 嵌入 JS 字符串前必须转义反斜杠：旧实现把 \d 直接写进 JS 字符串，
        // JS 里 "\d" 等于 "d"，数字类正则全部失效。
        let pattern = rawPattern
            .replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\"", with: "\\\"")
            .replacingOccurrences(of: "/", with: "\\/")
        return """
        (function(){
          var seen={}, out=[];
          var re=new RegExp("\(pattern)","i");
          var junk=['中字可播放','terms','privacy','support','pornstars','categories','popular scenes','真人视讯','item-collection-order','免费和高级用户','sod','2024','一本道','censored','uncensored','amateur','premium','login','sign up','home','首页','首頁','全部','更多','查看更多','热门','熱門','最新','排行榜','女优','女優','类别','類別','制作商','片商'];
          function thumbOf(img,node){
            var cands=[];
            if(img){
              cands.push(img.getAttribute('data-original'),img.getAttribute('data-src'),
                img.getAttribute('data-lazy-src'),img.getAttribute('data-webp'),
                (img.getAttribute('srcset')||'').split(',')[0].trim().split(' ')[0],
                (img.getAttribute('data-srcset')||'').split(',')[0].trim().split(' ')[0],
                img.src);
            }
            if(node){
              var v=node.querySelector('video');
              if(v) cands.push(v.getAttribute('poster'),v.getAttribute('data-src'));
              var bg=node.querySelector('[style*="background-image"]');
              if(bg){ var bm=(bg.getAttribute('style')||'').match(/url\\(["']?([^"')]+)/); if(bm) cands.push(bm[1]); }
            }
            for(var i=0;i<cands.length;i++){
              var u=(cands[i]||'').trim();
              if(!u||u.indexOf('data:')===0) continue;
              if(/logo|icon|avatar|no_image|placeholder|blank\\.gif|sprite/.test(u)) continue;
              if(u.indexOf('//')===0) u='https:'+u;
              return u;
            }
            return '';
          }
          var anchors=document.querySelectorAll('a[href]');
          for(var i=0;i<anchors.length;i++){
            var a=anchors[i];
            var m=(a.href||'').match(re);
            if(!m||seen[m[1]]) continue;
            var node=a, card=a;
            for(var d=0;d<5&&node.parentElement;d++){
              node=node.parentElement;
              var links=node.querySelectorAll('a[href]'), ids={};
              for(var q=0;q<links.length;q++){ var mm=(links[q].href||'').match(re); if(mm) ids[mm[1]]=1; }
              if(Object.keys(ids).length>1) break;
              card=node;
            }
            var img=card.querySelector('img')||a.querySelector('img');
            var heading=card.querySelector('h1,h2,h3,h4,.title,.video-title');
            var title=(a.getAttribute('title')||'').trim()||(img&&img.alt?img.alt.trim():'')
              ||(heading?(heading.innerText||'').trim():'');
            if(!title){
              var lines=(card.innerText||'').split('\\n').map(function(x){return x.trim();})
                .filter(function(x){
                  return x.length>2&&!/^\\d{1,2}:\\d{2}(:\\d{2})?$/.test(x)
                    &&!/^\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}$/.test(x)
                    &&!/^[\\d,.]+[KkMm万萬]?$/.test(x)&&!/^(HD|4K|720P|1080P|中字|字幕)$/i.test(x);
                });
              lines.sort(function(x,y){return y.length-x.length;});
              title=lines.length?lines[0]:'';
            }
            title=title.replace(/\\s+/g,' ').trim();
            var lt=title.toLowerCase();
            if(title.length<3||junk.indexOf(lt)>=0||lt.indexOf('visit our other')===0
              ||lt.indexOf('#')===0||lt.indexOf('censoreduncensored')>=0) continue;
            var thumb=thumbOf(img,card);
            var codeLike=/[A-Za-z]{2,}-?\\d{2,}/.test(title);
            if(!thumb&&!codeLike&&title.length<10) continue;
            seen[m[1]]=1;
            var durM=(card.innerText||'').match(/\\b\\d{1,2}:\\d{2}(:\\d{2})?\\b/);
            out.push({code:m[1],title:title,thumb:thumb,href:a.href,duration:durM?durM[0]:''});
            if(out.length>=120) break;
          }
          var maxPage=1;
          var pageLinks=document.querySelectorAll('a[href*="page"],.pagination a[href],nav a[href]');
          for(var j=0;j<pageLinks.length;j++){
            var href=pageLinks[j].href||'';
            var pm=href.match(/page[=\\/](\\d+)/)||href.match(/\\/(\\d+)\\/?(?:\\?[^/]*)?$/);
            if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
          }
          var cats=[], catSeen={};
          var navLinks=document.querySelectorAll('a[href]');
          for(var k=0;k<navLinks.length;k++){
            var na=navLinks[k], nhref=na.href||'', nname=(na.innerText||'').replace(/\\s+/g,' ').trim();
            if(nname.length<2||nname.length>16||junk.indexOf(nname.toLowerCase())>=0) continue;
            if(!/\\/(categories|category|tag|genre|models|actresses|star|series|channel)\\//.test(nhref)) continue;
            var path=nhref.replace(/^https?:\\/\\/[^/]+/,'');
            if(!path||catSeen[path]) continue;
            catSeen[path]=1;
            cats.push({name:nname,path:path});
            if(cats.length>=40) break;
          }
          return JSON.stringify({items:out,maxPage:maxPage,title:document.title||'',cats:cats});
        })()
        """
    }

    /// 123AV 主站列表提取（直连失败时 WebView 回退）：卡片 a[href*="/v/"]。
    static let main123List = """
    (function(){
      var seen={}, out=[];
      var anchors=document.querySelectorAll('a[href*="/v/"]');
      for(var i=0;i<anchors.length;i++){
        var a=anchors[i];
        var m=(a.href||'').match(/\\/v\\/([A-Za-z0-9\\-_]+)/);
        if(!m||seen[m[1]]) continue;
        var node=a, card=a;
        for(var d=0;d<5&&node.parentElement;d++){
          node=node.parentElement;
          var links=node.querySelectorAll('a[href*="/v/"]'), ids={};
          for(var q=0;q<links.length;q++){ var mm=(links[q].href||'').match(/\\/v\\/([A-Za-z0-9\\-_]+)/); if(mm) ids[mm[1]]=1; }
          if(Object.keys(ids).length>1) break;
          card=node;
        }
        var img=card.querySelector('img')||a.querySelector('img');
        var titleEl=card.querySelector('.card__title,h1,h2,h3,h4,.title');
        var title=(titleEl?(titleEl.innerText||'').trim():'')
          ||(a.getAttribute('title')||'').trim()
          ||(img&&img.alt?img.alt.trim():'');
        if(!title){
          var lines=(card.innerText||'').split('\\n').map(function(x){return x.trim();})
            .filter(function(x){return x.length>3&&!/^\\d{1,2}:\\d{2}(:\\d{2})?$/.test(x);});
          lines.sort(function(x,y){return y.length-x.length;});
          title=lines.length?lines[0]:'';
        }
        title=title.replace(/\\s+/g,' ').trim();
        if(title.length<3) continue;
        var thumb='';
        if(img){
          var cands=[img.getAttribute('data-original'),img.getAttribute('data-src'),
            img.getAttribute('data-lazy-src'),
            (img.getAttribute('srcset')||'').split(',')[0].trim().split(' ')[0],img.src];
          for(var c=0;c<cands.length;c++){
            var u=(cands[c]||'').trim();
            if(u&&u.indexOf('data:')!==0&&!/logo|icon|placeholder|blank/.test(u)){ thumb=u; break; }
          }
        }
        if(thumb.indexOf('//')===0) thumb='https:'+thumb;
        seen[m[1]]=1;
        var durM=(card.innerText||'').match(/\\b\\d{1,2}:\\d{2}(:\\d{2})?\\b/);
        out.push({code:m[1],title:title,thumb:thumb,href:a.href,duration:durM?durM[0]:''});
        if(out.length>=60) break;
      }
      var maxPage=1;
      var total=document.querySelector('.pager__total');
      if(total){ var tm=(total.innerText||'').match(/(\\d+)/); if(tm) maxPage=parseInt(tm[1],10); }
      var pageLinks=document.querySelectorAll('a[href*="page="]');
      for(var j=0;j<pageLinks.length;j++){
        var pm=(pageLinks[j].href||'').match(/[?&]page=(\\d+)/);
        if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
      }
      return JSON.stringify({items:out,maxPage:maxPage,title:document.title||''});
    })()
    """

    static let javdbList = """
    (function(){
      var seen={}, out=[];
      var anchors=document.querySelectorAll('a[href*="/v/"]');
      for(var i=0;i<anchors.length;i++){
        var a=anchors[i];
        var m=(a.href||'').match(/\\/v\\/([A-Za-z0-9]+)/);
        if(!m||seen[m[1]]) continue;
        var img=a.querySelector('img');
        var node=a, text='';
        for(var d=0;d<4&&node;d++){ node=node.parentElement; if(node) text=node.innerText||''; if(text.length>10) break; }
        var lines=text.split('\\n').map(function(x){return x.trim();}).filter(function(x){return x.length>2;});
        var title=(img&&img.alt)?img.alt:(lines.length?lines[0]:m[1]);
        if(title.trim()==='中字可播放'||title.trim().length<3) continue;
        seen[m[1]]=1;
        out.push({code:m[1],title:title,thumb:img?(img.getAttribute('data-src')||img.src||''):'',href:a.href});
        if(out.length>=60) break;
      }
      var maxPage=1;
      var pageLinks=document.querySelectorAll('a[href*="page="]');
      for(var j=0;j<pageLinks.length;j++){
        var pm=(pageLinks[j].href||'').match(/[?&]page=(\\d+)/);
        if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
      }
      return JSON.stringify({items:out,maxPage:maxPage,title:document.title||''});
    })()
    """

    static let detail = """
    (function(){
      function meta(p){var e=document.querySelector('meta[property="'+p+'"]');return e?e.content:'';}
      var h1=document.querySelector('h1')||document.querySelector('h2');
      var info='';
      var panel=document.querySelector('.movie-panel-info')||document.querySelector('.panel-block')||document.querySelector('.video-detail');
      if(panel) info=(panel.innerText||'').trim().slice(0,1200);
      var genres=[],actresses=[];
      var anchors=document.querySelectorAll('a[href]');
      for(var i=0;i<anchors.length;i++){
        var a=anchors[i],href=a.href||'',text=(a.innerText||'').trim();
        if(!text||text.length>24) continue;
        if(/\\/tags\\//.test(href)&&genres.indexOf(text)<0) genres.push(text);
        else if(/\\/actors\\//.test(href)&&actresses.indexOf(text)<0) actresses.push(text);
      }
      var html=document.documentElement.innerHTML.replace(/\\\\\\//g,'/');
      var adRe=/(stripchat|tsyndicate|exoclick|trafficjunky|juicyads|adnxs|doubleclick|vast|preroll|preview|thumb)/i;
      var streams=[],re=/https?:\\/\\/[^"'\\\\ ]+\\.(m3u8|mp4)[^"'\\\\ ]*/g,mm;
      while((mm=re.exec(html))!==null){ if(!adRe.test(mm[0])&&streams.indexOf(mm[0])<0) streams.push(mm[0]); if(streams.length>=5) break; }
      var vids=document.querySelectorAll('video');
      for(var k=0;k<vids.length;k++){ var s=vids[k].currentSrc||vids[k].src||(vids[k].querySelector('source')||{}).src; if(s&&!adRe.test(s)&&streams.indexOf(s)<0) streams.push(s); }
      try{ var res=performance.getEntriesByType('resource');
        for(var r2=0;r2<res.length;r2++){ var ru=res[r2].name||'';
          if(/\\.(m3u8|mp4)(\\?|$)/.test(ru)&&!adRe.test(ru)&&streams.indexOf(ru)<0) streams.push(ru); }
      }catch(e){}
      if(streams.length===0){ var pb=document.querySelector('.fluid_initial_play_button,.vjs-big-play-button,video');
        if(pb){ try{pb.click();}catch(e){} } }
      var magnets=[],mseen={};
      var mlinks=document.querySelectorAll('a[href^="magnet:"]');
      for(var n=0;n<mlinks.length;n++){
        var ma=mlinks[n],uri=ma.href||'';
        if(!uri||mseen[uri]) continue;
        mseen[uri]=1;
        var item=ma.closest('.item')||ma.parentElement;
        var name=(ma.innerText||'').trim();
        var metaText='';
        if(item){
          var clone=item.cloneNode(true);
          var ca=clone.querySelectorAll('a');
          for(var q=0;q<ca.length;q++) ca[q].remove();
          metaText=(clone.innerText||'').replace(/\\s+/g,' ').trim().slice(0,120);
          if(!name){ var nl=(item.innerText||'').split('\\n').map(function(x){return x.trim();}).filter(function(x){return x.length>3;}); name=nl.length?nl[0]:uri.slice(0,60); }
        }
        magnets.push({name:name||uri.slice(0,60),uri:uri,meta:metaText});
        if(magnets.length>=50) break;
      }
      var sources=[],sseen={};
      var sels=document.querySelectorAll('a[href],button,[data-link],[data-src],[data-embed],[data-server]');
      for(var s2=0;s2<sels.length;s2++){
        var el=sels[s2],st=(el.innerText||el.textContent||'').replace(/\\s+/g,' ').trim();
        var su=el.getAttribute('data-link')||el.getAttribute('data-src')||el.getAttribute('data-embed')||el.href||'';
        if(!st||st.length>28||!/^(stream|server|播放源|线路|線路)/i.test(st)) continue;
        if(!/^https?:\\/\\//.test(su)||sseen[su]) continue;
        sseen[su]=1; sources.push({name:st,embed:su});
        if(sources.length>=10) break;
      }
      return JSON.stringify({
        title:(h1?h1.innerText.trim():'')||meta('og:title')||document.title||'',
        cover:meta('og:image'),info:info,genres:genres.slice(0,12),
        actresses:actresses.slice(0,8),streams:streams,magnets:magnets,sources:sources
      });
    })()
    """
}
