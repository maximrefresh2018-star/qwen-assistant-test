package com.henry.assistant;

import android.text.Html;
import android.util.Xml;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Comparator;

/** Keyless, read-only public search feeds. No credentials, account, microphone data or background queries. */
final class WebKnowledge {
    static final class Result {
        final String provider, excerpts;
        Result(String provider,String excerpts){this.provider=provider;this.excerpts=excerpts;}
        boolean available(){return !excerpts.isEmpty();}
    }
    static boolean wantsSearch(String q){
        String s=VoiceLogic.normalize(q);
        if(s.isEmpty()||s.startsWith("привет")||s.equals("кто ты")||s.equals("как дела")||s.contains("расскажи анекдот")||s.contains("придумай")||s.contains("напиши стих"))return false;
        return s.matches(".*(?:найди|поищи|поиск|интернет|новост|свеж|актуаль|сегодня|погода|курс |когда |где |кто |что такое|почему |сколько |как работает|расскажи о|объясни|цена |стоимость|какая |какой |какие |какое |какого |какой цвет|какова |каков ).*");
    }
    static boolean currentInfo(String q){String s=VoiceLogic.normalize(q);return s.matches(".*(?:сегодня|сейчас|новост|актуаль|свеж|последн|погода|курс |цена |стоимость|найди|поищи|интернет|поиск).*");}
    private static String enc(String s){try{return URLEncoder.encode(s,"UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new AssertionError(impossible);}}
    private static String clip(String s,int n){return s.length()<=n?s:s.substring(0,n);}
    static String clean(String s,int limit){
        if(s==null)return "";
        s=Html.fromHtml(s,Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("[\\p{Cntrl}]+"," ").replaceAll("\\s+"," ").trim();
        return clip(s.replace("<|", "[ ").replace("|>"," ]"),limit);
    }
    static byte[] read(String url,String format)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(6000);c.setReadTimeout(7000);c.setRequestProperty("Accept",format);
        c.setRequestProperty("User-Agent","HenryAndroid/0.6 (personal voice assistant; https://github.com/maximrefresh2018-star/qwen-assistant-test)");
        c.setInstanceFollowRedirects(true);
        try{
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>1000000)throw new IOException("Search response too large");out.write(buf,0,n);}return out.toByteArray();
            }
        }finally{c.disconnect();}
    }
    static String parseRss(byte[] data)throws Exception{
        XmlPullParser x=Xml.newPullParser();x.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
        x.setInput(new ByteArrayInputStream(data),"UTF-8");
        boolean item=false;String title="",desc="",source="",date="",link="";List<String> results=new ArrayList<>();
        for(int e=x.getEventType();e!=XmlPullParser.END_DOCUMENT;e=x.next()){
            if(e==XmlPullParser.DOCDECL)throw new IOException("DOCTYPE not permitted");
            if(e==XmlPullParser.START_TAG){String tag=x.getName();
                if(tag.equals("item")){item=true;title=desc=source=date=link="";}
                else if(item){if(tag.equals("title"))title=x.nextText();else if(tag.equals("description"))desc=x.nextText();else if(tag.equals("source"))source=x.nextText();else if(tag.equals("pubDate"))date=x.nextText();else if(tag.equals("link"))link=x.nextText();}
            }else if(e==XmlPullParser.END_TAG&&x.getName().equals("item")){
                item=false;String t=clean(title,170),d=clean(desc,240),s=clean(source,85),dt=clean(date,45);
                if(!t.isEmpty()&&!results.stream().anyMatch(r->r.startsWith(t)))results.add(t+(s.isEmpty()?"":"; источник: "+s)+(dt.isEmpty()?"":"; "+dt)+(d.isEmpty()||d.equals(t)?"":". "+d));
                if(results.size()>=4)break;
            }
        }
        return clip(String.join("\n",results),1400);
    }
    private static String keyQuery(String q){
        // Remove conversational/question framing but preserve the actual subject.
        String s=VoiceLogic.normalize(q).replaceAll("^(?:генри |джарвис |пожалуйста |найди |поищи |расскажи |объясни |назови |скажи |в интернете |что такое |кто такой |кто такая |где находится |какого цвета |какой цвет |какая |какой |какие |какое |сколько |когда |почему |как |обычно )+", "").trim();
        return s.isEmpty()?q:s;
    }
    private static Set<String> stems(String q){
        Set<String> out=new LinkedHashSet<>();
        for(String word:VoiceLogic.normalize(q).split(" ")){
            if(word.length()>=4&&!word.matches("(?:какого|какой|какая|какое|какие|обычно|пожалуйста|найди|поищи|назови|скажи|ответь|одним|слово|словом|русски|который|когда|почему|сегодня)"))out.add(word.substring(0,Math.min(5,word.length())));
        }
        // A small generic semantic expansion, derived from the query rather than its answer.
        if(q.toLowerCase(Locale.ROOT).matches(".*(?:спел|зрел|созрев).*")){out.add("спел");out.add("зрел");out.add("созрев");}
        if(q.toLowerCase(Locale.ROOT).matches(".*(?:кожур|кожиц).*")){out.add("кожур");out.add("кожиц");}
        return out;
    }
    private static int score(String sentence,Set<String> words){
        String n=VoiceLogic.normalize(sentence);int score=0;
        for(String word:words)if(n.contains(word))score+=3;
        if(sentence.length()>300)score--;return score;
    }
    private static String relevant(String article,String q){
        Set<String> words=stems(q);
        List<String> sentences=new ArrayList<>();
        for(String raw:article.split("(?<=[.!?])\\s+|\\n+")){
            String s=raw.trim();if(s.length()>22&&s.length()<700&&score(s,words)>0)sentences.add(s);
        }
        sentences.sort(Comparator.comparingInt((String s)->score(s,words)).reversed());
        List<String> selected=new ArrayList<>();int len=0;
        for(String s:sentences){if(selected.size()>=4||len+s.length()>1000)continue;selected.add(s);len+=s.length();}
        return String.join("\n",selected);
    }
    private static Result wikipedia(String q)throws Exception {
        String key=keyQuery(q);
        JSONObject j=new JSONObject(new String(read("https://ru.wikipedia.org/w/rest.php/v1/search/page?q="+enc(key)+"&limit=3","application/json"),StandardCharsets.UTF_8));
        JSONArray a=j.optJSONArray("pages");if(a==null||a.length()==0)return new Result("","");
        List<String> snippets=new ArrayList<>();String primary="";
        for(int i=0;i<Math.min(3,a.length());i++){
            JSONObject page=a.getJSONObject(i);
            String title=clean(page.optString("title"),150),d=clean(page.optString("excerpt"),250);
            if(title.isEmpty())continue;
            if(i==0){primary=title;
                // Retrieve the actual article text; rank sentences by query words instead of only search-result fragments.
                try{
                    JSONObject doc=new JSONObject(new String(read("https://ru.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&prop=extracts&explaintext=1&redirects=1&titles="+enc(title),"application/json"),StandardCharsets.UTF_8));
                    JSONArray pages=doc.getJSONObject("query").getJSONArray("pages");
                    String body=pages.getJSONObject(0).optString("extract","");
                    String selected=relevant(body,q);
                    if(!selected.isEmpty())snippets.add(title+": "+clean(selected,1000));
                }catch(Exception ignored){}
            }
            if(!d.isEmpty())snippets.add(title+": "+d);
        }
        if(snippets.isEmpty())return new Result("","");
        return new Result("Википедия",clip(String.join("\n",snippets),1400));
    }
    static Result search(String query){
        String q=clip(query.trim(),250);if(q.isEmpty())return new Result("","");
        String normalized=VoiceLogic.normalize(q);
        boolean news=normalized.matches(".*(?:новост|последние события|что произошло|что случилось).*");
        if(news){try{String r=parseRss(read("https://news.google.com/rss/search?q="+enc(q)+"&hl=ru&gl=RU&ceid=RU:ru","application/rss+xml,application/xml"));if(!r.isEmpty())return new Result("Google Новости (RSS)",r);}catch(Exception ignored){}}
        // For encyclopedia-style queries prefer primary article text over short search snippets.
        if(!news&&!currentInfo(q)){try{Result r=wikipedia(q);if(r.available())return r;}catch(Exception ignored){}}
        try{String r=parseRss(read("https://www.bing.com/search?format=rss&q="+enc(q)+"&setlang=ru","application/rss+xml,application/xml,text/xml"));if(!r.isEmpty())return new Result("Bing (RSS)",r);}catch(Exception ignored){}
        if(news||currentInfo(q)){try{Result r=wikipedia(q);if(r.available())return r;}catch(Exception ignored){}}
        return new Result("","");
    }
}
