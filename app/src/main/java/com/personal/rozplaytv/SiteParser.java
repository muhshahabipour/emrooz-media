package com.personal.rozplaytv;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Parses public page structure only. Never evaluates scripts or performs I/O. */
public final class SiteParser {
    private SiteParser() { }

    public static JSONObject parse(String html, String pageUrl) throws JSONException {
        return new Parser(html == null ? "" : html, pageUrl == null ? "" : pageUrl).parse();
    }

    static String detailTitle(String html,String url)throws JSONException{
        Parser parser=new Parser(html,url);
        return parser.login()?"":parser.parseDetail().optString("title");
    }

    private static final class Parser {
        private final Document doc;
        private final Element main;
        private final String page;
        private final URI origin;
        private final JSONObject result = new JSONObject();
        private final JSONArray cards = new JSONArray(), sources = new JSONArray(), seasons = new JSONArray();
        private final JSONArray forms = new JSONArray(), links = new JSONArray(), comments = new JSONArray();
        private final JSONArray messages = new JSONArray(), text = new JSONArray(), pagination = new JSONArray();
        private final Set<String> sourceKeys = new LinkedHashSet<String>();
        private final Set<Element> sourceElements = new LinkedHashSet<Element>();
        private final JSONArray browseLinks = new JSONArray();
        private boolean series;
        private JSONObject streamState=new JSONObject();
        private String subtitleParent="";
        private String authState="unknown";

        Parser(String html, String pageUrl) {
            page = absolute(pageUrl, null);
            origin = uri(page);
            doc = Jsoup.parse(html, page);
            for(Element script:doc.select("script")) {
                String code=script.data();
                Matcher parent=Pattern.compile("SubParentName\\s*=\\s*[\"\']([0-9]+/[A-Za-z0-9 _.-]+)[\"\']").matcher(code);
                if(code.contains("/json/subtitle/")&&parent.find()&&path(page).contains("/"+parent.group(1).split("/")[0]+"/"))subtitleParent=parent.group(1);
                Matcher assignment=Pattern.compile("\\b(?:var\\s+)?STREAM\\s*=\\s*(\\{)").matcher(code);
                if(assignment.find())try { streamState=new JSONObject(jsonObjectLiteral(code,assignment.start(1))); } catch(Exception ignored) { }
            }
            // Remove executable/non-visible content before producing any user-visible text.
            doc.select("script,style,noscript,template,iframe,object,embed").remove();
            for(Element link:doc.select("a[href]")){
                if(ancestor(link,"[hidden],template")!=null)continue;
                String target=url(link.attr("href"),true);if(target.isEmpty())continue;
                if(path(target).matches("(?i)^/user/logout/?$")){authState="authenticated";break;}
                if(path(target).matches("(?i)^/user/(login|signin)/?$"))authState="guest";
            }
            collectBrowseLinks();
            Element content = doc.selectFirst(".content");
            Element chosen = null;
            if (content != null) for (Element child : content.children()) {
                if (child.normalName().equals("div")) { chosen = child; break; }
            }
            main = chosen != null ? chosen : content != null ? content : doc.body();
            main.select(".sidebar,aside,header,footer,[hidden]").remove();
            for(Element navigation:main.select("nav"))
                if(!navigation.is(".pagination,.paging,.pager,.page-numbers,.wp-pagenavi")
                    &&navigation.selectFirst(".pagination,.paging,.pager,.page-numbers,.wp-pagenavi") == null)navigation.remove();
        }

        /** Capture read-only catalog destinations before stripping site navigation. */
        private void collectBrowseLinks() {
            Set<String> seen = new LinkedHashSet<String>();
            String menu = "header a[href],nav a[href],.dropdown-menu a[href],.navbar a[href],.sub-menu a[href],.menu a[href]";
            // Some desktop/mobile layouts put the dropdown in an unclassified wrapper.
            for (Element link : doc.select(menu+",a[href]")) {
                if (browseLinks.length() >= 230) break;
                String target = url(link.attr("href"), true);
                if (target.isEmpty() || !path(target).matches("(?i)^/(archive|page|channels?|boxoffice|box-office|categor(?:y|ies)|films?|series|artists?|people|actors?|directors?|genres?|tags?)(?:/.*)?$")) continue;
                String title = clean(link.text());
                if (title.isEmpty()) title = clean(link.attr("title"));
                if (title.isEmpty()) title = clean(link.attr("aria-label"));
                if (title.isEmpty() || title.length() > 90 || !title.matches("(?s).*[\\u0600-\\u06ff].*")
                    || !seen.add(title + "|" + target)) continue;
                try {
                    browseLinks.put(new JSONObject().put("title", title).put("url", target));
                } catch (JSONException ignored) { }
            }
        }

        JSONObject parse() throws JSONException {
            boolean requiresLogin=login();
            result.put("title", clean(doc.title())).put("url", page).put("requiresLogin", requiresLogin).put("authState",requiresLogin?"guest":authState);
            series = main.selectFirst("select#cseason option, .eSbox") != null;
            parseSeasons();
            parseSources();
            parseCards();
            result.put("detail", parseDetail());
            parseForms();
            parseComments();
            parseLinks();
            parseMessagesAndText();
            return result.put("cards", cards).put("sources", sources).put("seasons", seasons)
                .put("forms", forms).put("links", links).put("comments", comments)
                .put("messages", messages).put("text", text).put("pagination", pagination).put("browseLinks",browseLinks);
        }

        private boolean login() {
            if (loginPath(page)) return true;
            for (Element form : main.select("form")) {
                String action = form.attr("action").trim().isEmpty() ? page : url(form.attr("action"), true);
                if (action.isEmpty()) continue;
                if (loginPath(action)) return true;
                if (path(action).matches("(?i).*/(?:register|registration|signup|sign-up)/?")) continue;
                if (passwordChangeIntent(form, action)) continue;
                boolean password = form.selectFirst("input[type=password]") != null;
                boolean username = form.selectFirst("input[name=username],input[name=user],input[name=login],input[name=email]") != null;
                if (password && username) return true;
                boolean mobile = form.selectFirst("input[name=mobile],input[name=phone],input[name=mobile_number]") != null;
                String submit = clean(form.select("button,input[type=submit]").text() + " " + form.select("input[type=submit]").attr("value"));
                if (mobile && (submit.contains("ورود") || lower(submit).contains("login") || lower(submit).contains("sign in"))) return true;
            }
            return false;
        }

        private boolean passwordChangeIntent(Element form, String action) {
            String target = lower(path(action));
            if (target.matches(".*/(?:user|account|settings|profile)/(?:password|passwords|credentials|change-password|change_password|reset-password|reset_password)(?:/.*)?")
                || target.matches(".*/(?:change[-_]?password|reset[-_]?password|password[-_]?(?:change|reset))(?:/.*)?")) return true;
            if (form.select("input[type=password]").size() > 1) return true;
            for (Element field : form.select("input")) {
                String autocomplete = " " + lower(clean(field.attr("autocomplete"))) + " ";
                if (autocomplete.contains(" new-password ")) return true;
                String name = lower(field.attr("name")).replaceAll("[-_]", "");
                if (name.matches("(?:npassword[0-9]*|newpassword[0-9]*|passwordconfirmation|confirmpassword|repeatpassword|password2|repassword)")) return true;
            }
            return false;
        }

        private void parseCards() throws JSONException {
            Map<String, JSONObject> found = new LinkedHashMap<String, JSONObject>();
            int catalogOrder=0;
            Map<String, Integer> titleRanks=new LinkedHashMap<String,Integer>(), imageRanks=new LinkedHashMap<String,Integer>();
            for(Element a:main.select("h1 a[href],h2 a[href],h3 a[href],h4 a[href],.ty-compact-list a[href],.postTitle a[href],.title a[href],a[href]:has(img),a[href][data-bg],a[href][style*=background],.artist a[href],.actor a[href],.director a[href],a[href*='actor='],a[href*='director=']")){
                String target=url(a.attr("href"),true);
                if(target.isEmpty()||(!isPost(target)&&!isPerson(target))||equalPage(target,page))continue;
                if(ancestor(a,"#commentsTop,.cseason,.pagination,.navigation")!=null)continue;
                Element box=cardBox(a,target),img=a.selectFirst("img");
                if(img==null)for(Element other:box.select("a[href]:has(img)"))if(equalPage(url(other.attr("href"),true),target)){img=other.selectFirst("img");break;}
                TitleCandidate candidate=cardTitle(a,box,img,target);
                String title=candidate.text;int rank=candidate.rank;
                if(title.isEmpty())title=slugTitle(target);
                String art=image(img);
                if(art.isEmpty())art=linkedArtwork(a);
                String aspect=imageAspect(img,art);
                int artRank=art.isEmpty()?0:aspect.equals("portrait")?3:aspect.equals("landscape")?1:2;
                JSONObject card=found.get(target);
                if(card==null){
                    String kind=isPerson(target)?"person":path(target).contains("/post/series/")?"series":path(target).contains("/post/film/")?"film":seriesKind(box);
                    card=new JSONObject().put("id",id(target)).put("kind",kind).put("title",title).put("url",target).put("image",art).put("imageAspect",aspect).put("heroImage",aspect.equals("landscape")?art:"")
                        .put("titleNeedsLookup",rank<4&&isPost(target)).put("subtitle",metadataCaption(box)).put("lists",new JSONArray()).put("catalog",false);
                    found.put(target,card);titleRanks.put(target,rank);imageRanks.put(target,artRank);
                }else{
                    if(rank>titleRanks.get(target)){card.put("title",title).put("titleNeedsLookup",rank<4&&isPost(target));titleRanks.put(target,rank);}
                    if(artRank>imageRanks.get(target)){card.put("image",art).put("imageAspect",aspect);imageRanks.put(target,artRank);}
                    if(aspect.equals("landscape")&&!art.isEmpty())card.put("heroImage",art);
                }
                if(ancestor(a,"h3")!=null&&ancestor(a,".postMeta")!=null){
                    if(!card.optBoolean("catalog"))card.put("catalogOrder",catalogOrder++);
                    card.put("catalog",true).put("summary",firstText(box,".summary,.story,.postStory,.description,.postContent,.entry-content,.plot,.text-justify"));
                    JSONArray metadata=new JSONArray();Element heading=ancestor(a,"h3");
                    if(heading!=null&&heading.parent()!=null)for(Element row:heading.parent().children()){
                        if(row==heading||!row.normalName().equals("div")||row.hasClass("likebox")||row.hasClass("text-justify")||row.selectFirst("button,input,.watchlist")!=null)continue;
                        boolean otherPost=false;for(Element link:row.select("a[href]")){String other=url(link.attr("href"),true);if(isPost(other)&&!equalPage(other,target)){otherPost=true;break;}}
                        if(otherPost)continue;
                        String info=metadataText(row);if(!info.isEmpty()&&info.length()<=500)metadata.put(info);
                    }
                    card.put("metadata",metadata);
                    JSONArray votes=new JSONArray();
                    Element post=ancestor(a,".postMeta");
                    if(post!=null)for(Element vote:post.select(".likebox .likeDislike[data-id][data-action]")){
                        String action=vote.attr("data-action"),voteId=vote.attr("data-id");
                        if(!voteId.equals(card.optString("id"))||!(action.equals("plike")||action.equals("pdislike")))continue;
                        String label=clean(vote.text());
                        if(!label.isEmpty())votes.put(new JSONObject().put("id",voteId).put("action",action).put("label",label));
                    }
                    card.put("votes",votes);
                    String subtitle=metadataCaption(box);
                    if(!subtitle.isEmpty())card.put("subtitle",subtitle);
                }
                Element listItem=ancestor(a,".ty-compact-list");
                if(listItem!=null){JSONArray memberships=card.getJSONArray("lists");for(String state:new String[]{"watch","favorite","watched"})if(listItem.hasClass(state+"List")){
                    boolean present=false;for(int i=0;i<memberships.length();i++)if(state.equals(memberships.optString(i)))present=true;if(!present)memberships.put(state);
                }}
            }
            // The catalog's three controls carry the same membership state as detail pages.
            Map<String, Set<String>> selectedLists = new LinkedHashMap<String, Set<String>>();
            for (Element control : main.select(".watchlist[value][value2]")) {
                String itemId=control.attr("value"), state=control.attr("value2");
                if(itemId.isEmpty()||!(state.equals("watch")||state.equals("favorite")||state.equals("watched"))||!control.hasClass("btn-warning"))continue;
                if(!selectedLists.containsKey(itemId))selectedLists.put(itemId,new LinkedHashSet<String>());
                selectedLists.get(itemId).add(state);
            }
            for(JSONObject card:found.values()){
                Set<String> selected=selectedLists.get(card.optString("id"));
                if(selected!=null){
                    JSONArray members=card.getJSONArray("lists");
                    for(String state:selected){
                        boolean present=false;
                        for(int i=0;i<members.length();i++)if(state.equals(members.optString(i)))present=true;
                        if(!present)members.put(state);
                    }
                }
                cards.put(card);
            }
            parseHome(found);
            result.put("watchlist",new JSONObject().put("available",main.selectFirst("#filmList,#seriesList,.btnFilterType")!=null));
        }
        private static final class TitleCandidate {
            String text="";int rank;
            void offer(String value,int priority){
                value=clean(value);
                if(value.isEmpty()||value.matches("(?i)^(?:قسمت(?:\\s+.*)?|فصل\\s+[۰-۹0-9]+|پخش آنلاین|دانلود(?: مستقیم)?|مشاهده(?: جزئیات)?|poster|cover|image|play|download|details)$"))return;
                if(value.endsWith("…")||value.endsWith("..."))priority=Math.min(priority,1);
                if(priority>rank){text=value;rank=priority;}
            }
        }
        private TitleCandidate cardTitle(Element anchor,Element box,Element img,String target){
            TitleCandidate title=new TitleCandidate();
            for(Element heading:box.select("h1,h2,h3,h4,.postTitle,.title,.filmTitle,.seriesTitle")){
                boolean matching=false,unrelated=false;
                for(Element link:heading.select("a[href]")){
                    String other=url(link.attr("href"),true);
                    if(equalPage(other,target))matching=true;
                    else if(isPost(other)||isPerson(other))unrelated=true;
                }
                if(!unrelated&&(matching||heading.selectFirst("a[href]")==null&&(heading.is(".postTitle,.title,.filmTitle,.seriesTitle")||box.is(".ty-compact-list,article,.postMeta"))))title.offer(heading.text(),6);
            }
            for(Element link:box.select("a[href]"))if(equalPage(url(link.attr("href"),true),target)){
                title.offer(link.attr("title"),5);
                title.offer(link.text(),4);
                title.offer(link.attr("aria-label"),3);
            }
            title.offer(anchor.attr("title"),5);
            title.offer(anchor.text(),4);
            if(img!=null){title.offer(img.attr("title"),3);title.offer(img.attr("alt"),2);}
            return title;
        }
        private void parseHome(Map<String,JSONObject> found)throws JSONException{
            JSONArray featured=new JSONArray(),sections=new JSONArray();Set<String> slides=new LinkedHashSet<String>();
            for(Element link:main.select("#homeslider .carousel-inner a.carousel-item[href]")){
                String target=url(link.attr("href"),true),art=image(link.selectFirst("img"));JSONObject card=found.get(target);
                if(card==null||art.isEmpty()||!slides.add(target))continue;
                featured.put(new JSONObject(card.toString()).put("heroImage",art));
            }
            for(Element heading:main.select("h2")){
                String label=clean(heading.text()),key="";
                if(label.contains("فیلم")&&label.contains("برگزیده"))key="featured-films";
                else if(label.contains("مشاهدات")&&label.contains("پخش"))key="recent-streams";
                else if(label.contains("سریال")&&(label.contains("بروز")||label.contains("به روز")||label.contains("به‌روز")))key="updated-series";
                if(key.isEmpty()||heading.parent()==null||heading.parent().parent()==null)continue;
                Element header=heading.parent(),box=header.parent();if(box==main||box.select("h2").size()!=1)continue;
                JSONArray items=new JSONArray();Set<String> seen=new LinkedHashSet<String>();String more="";
                for(Element a:header.select("a[href]")){String target=url(a.attr("href"),true);if(!target.isEmpty()&&!isPost(target)){more=target;break;}}
                for(Element link:box.select("a[href]:has(img)")){
                    String target=url(link.attr("href"),true);JSONObject card=found.get(target);if(card==null||!seen.add(target))continue;
                    Element img=link.selectFirst("img");String art=image(img),aspect=imageAspect(img,art);JSONObject item=new JSONObject(card.toString()).put("image",art).put("imageAspect",aspect).put("heroImage",aspect.equals("landscape")?art:"");
                    String subtitle=clean(link.text());if(!subtitle.isEmpty())item.put("subtitle",subtitle);items.put(item);
                }
                sections.put(new JSONObject().put("id",key).put("title",label).put("moreUrl",more).put("cards",items));
            }
            result.put("featured",featured).put("sections",sections);
        }
        private Element cardBox(Element anchor,String target){
            Element box=anchor;
            for(Element p=anchor.parent();p!=null&&p!=main;p=p.parent()){
                boolean unrelated=false;
                for(Element link:p.select("a[href]")){String other=url(link.attr("href"),true);if(isPost(other)&&!equalPage(other,target)){unrelated=true;break;}}
                if(unrelated)break;
                box=p;if(p.hasClass("postMeta")||p.hasClass("ty-compact-list")||p.normalName().equals("article"))break;
            }
            return box;
        }
        private String imageAspect(Element img,String target){
            if(img==null)return "";
            double w=0,h=0;
            try{w=Double.parseDouble(img.attr("width"));h=Double.parseDouble(img.attr("height"));}catch(Exception ignored){}
            if(w<=0||h<=0){Matcher size=Pattern.compile("/img/([0-9]+)-([0-9]+)/").matcher(target);if(size.find()){w=Double.parseDouble(size.group(1));h=Double.parseDouble(size.group(2));}}
            return w>0&&h>0?(w>h?"landscape":"portrait"):"";
        }

        private String metadataCaption(Element box){
            Element caption=box.selectFirst(".subtitle,.genre,.postYear,.year,.postInfo,.meta");
            return caption==null?"":metadataText(caption);
        }

        private String metadataText(Element row){
            Element copy=row.clone();
            boolean values=false;
            // Match the field label, not the number of words in a person's name.
            String plain=clean(row.text()).replaceAll("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]", "");int colon=plain.indexOf(':');
            if(colon>=0)values=plain.substring(0,colon).trim().matches("(?i)(?:ژانر|کشور|زبان|کارگردان|خالق سریال|ستارگان|بازیگران|بازیگر|genre|country|language|director|creator|cast|stars)");
            values=values||row.hasClass("genre")||row.selectFirst("a[href*=/genre/]")!=null;
            if(values){
                // Empty spl nodes are real entry boundaries even when values are spans.
                for(Element separator:copy.select("spl"))separator.text("، ");
                int index=0;
                for(Element entry:copy.select("a"))if(!clean(entry.text()).isEmpty()){if(index++>0)entry.prependText("، ");}
            }
            for(Element inline:copy.select("a,span,spl")){inline.prependText(" ");inline.appendText(" ");}
            String text=clean(copy.text());
            if(values)text=text.replaceAll("\\s*[،,·|]\\s*","، ").replaceAll("،(?:\\s*،)+","،").replaceAll("\\s+"," ").trim();
            return text;
        }

        private JSONObject parseDetail() throws JSONException {
            if(!isPost(page))return new JSONObject();
            Element heading=null;
            for(Element link:main.select("h1 a[href],h2 a[href],h3 a[href]"))
                if(equalPage(url(link.attr("href"),true),page)){heading=ancestor(link,"h1,h2,h3");break;}
            boolean legacyHeading=heading!=null&&ancestor(heading,".postMeta")!=null;
            if(heading==null)for(Element candidate:main.select(".postMeta h1,.postMeta h2")){
                boolean otherPost=false;
                for(Element link:candidate.select("a[href]"))if(isPost(url(link.attr("href"),true))&&!equalPage(url(link.attr("href"),true),page))otherPost=true;
                if(!otherPost){heading=candidate;legacyHeading=true;break;}
            }
            if (heading == null) return new JSONObject();
            String title = clean(heading.text());
            Element container = heading.parent();
            Element postBox=ancestor(heading,".postMeta");
            if(postBox==null&&container!=null&&container.parent()!=null)postBox=container.parent().selectFirst(".postMeta");
            Element image = container.selectFirst("img");
            if(image==null&&postBox!=null)image=postBox.selectFirst("img");
            if (image == null && container.parent() != null) image = container.parent().selectFirst("img");
            if (image == null) image = main.selectFirst(".poster img,.postPoster img,img.poster");
            JSONArray metadata = new JSONArray();
            Set<String> seen = new LinkedHashSet<String>();
            Element detailScope=legacyHeading||postBox==null?main:postBox;
            for (Element meta : detailScope.select(".postInfo li,.postInfo p,.metadata > *,.postMeta .meta,.postMeta .info > *")) {
                String s = metadataText(meta);
                if (!s.isEmpty() && seen.add(s)) metadata.put(s);
            }
            if(metadata.length()==0&&postBox!=null)for(Element info:postBox.children()){
                if(!info.normalName().equals("div")||info.hasClass("likebox")||info.hasClass("text-justify"))continue;
                for(Element row:info.children()){
                    if(!row.normalName().equals("div")||row.selectFirst("button,input,h2,h3")!=null)continue;
                    boolean otherPost=false;for(Element link:row.select("a[href]")){String target=url(link.attr("href"),true);if(isPost(target)&&!equalPage(target,page)){otherPost=true;break;}}
                    if(otherPost)continue;
                    String infoText=metadataText(row);if(!infoText.isEmpty()&&infoText.length()<=500&&seen.add(infoText))metadata.put(infoText);
                }
            }
            JSONObject watch = new JSONObject().put("watch", false).put("favorite", false).put("watched", false);
            String detailId = id(page);
            for (Element button : main.select(".watchlist[value][value2]")) {
                if (detailId.isEmpty() || !detailId.equals(button.attr("value"))) continue;
                String state = button.attr("value2");
                if (state.equals("watch") || state.equals("favorite") || state.equals("watched")) {
                    watch.put(state, button.hasClass("btn-warning"));
                }
            }
            return new JSONObject().put("id", detailId).put("kind", (series||path(page).contains("/post/series/")) ? "series" : "film")
                .put("title", title).put("image", image(image))
                .put("summary", firstText(detailScope, ".summary,.story,.postStory,.description,.postContent,.entry-content,.plot,.text-justify"))
                .put("metadata", metadata).put("watch", watch);
        }

        private void parseSeasons() throws JSONException {
            Set<String> ids = new LinkedHashSet<String>();
            for (Element option : main.select("select#cseason option")) {
                String id = digits(option.attr("value"));
                if (!id.matches("[0-9]+") || !ids.add(id)) continue;
                seasons.put(new JSONObject().put("id", id).put("label", clean(option.text())).put("selected",option.hasAttr("selected")));
            }
            if (series) for (Element season : main.select(".cseason[id]")) {
                String id = seasonId(season);
                if (!id.isEmpty() && ids.add(id)) seasons.put(new JSONObject().put("id", id).put("label", id));
            }
        }

        // Read inert JSON only; script expressions and executable assignments are never evaluated.
        private String jsonObjectLiteral(String code,int start) {
            boolean quoted=false,escaped=false;int depth=0;
            for(int i=start;i<code.length()&&i-start<2000000;i++) {
                char c=code.charAt(i);
                if(quoted){if(escaped)escaped=false;else if(c=='\\')escaped=true;else if(c=='"')quoted=false;continue;}
                if(c=='"')quoted=true;else if(c=='{')depth++;else if(c=='}'&&--depth==0)return code.substring(start,i+1);
            }
            return "";
        }

        private void parseSources() throws JSONException {
            for (Element season : main.select(".cseason")) {
                for (Element group : season.children()) {
                    if (!group.normalName().equals("div")) continue;
                    Element header = null;
                    for (Element child : group.children()) if (child.hasClass("dlbox-color")) { header = child; break; }
                    String quality = header == null ? "" : clean(header.text());
                    int start=sources.length();String sample="",subtitles="";
                    for(Element link:group.select("a[href]")){
                        String label=clean(link.text()),target=url(link.attr("href"),true);
                        if(target.isEmpty())continue;
                        if(label.contains("نمونه کیفیت")&&path(target).matches("(?i).*/[^/]+\\.(?:jpg|jpeg|png|webp)$")&&uri(target).getRawQuery()==null){sample=target;sourceElements.add(link);}
                        if(label.contains("سایر زیرنویس")){subtitles=target;sourceElements.add(link);}
                    }
                    for (Element item : group.select("[onclick],a[href]")) if(!sourceElements.contains(item))addSource(item, quality, series ? seasonId(season) : "");
                    addSyncedSubtitles(group,quality,series?seasonId(season):"");
                    for(int i=start;i<sources.length();i++)sources.getJSONObject(i).put("sampleImage",sample).put("subtitlePageUrl",subtitles);
                }
            }
            // Standalone direct download/subtitle/audio links are also used on some pages.
            for (Element item : main.select("a[href],[onclick]")) {
                if (ancestor(item, ".cseason") == null) addSource(item, "", "");
            }
        }

        private void addSyncedSubtitles(Element group,String quality,String season)throws JSONException {
            if(subtitleParent.isEmpty())return;
            Element trigger=null;for(Element el:group.select("[onclick]"))if(el.attr("onclick").trim().startsWith("streamSubtitles(")){trigger=el;break;}
            if(trigger==null)return;
            Matcher call=Pattern.compile("^streamSubtitles\\(\\s*[\"\']([A-Za-z0-9_-]+)[\"\']\\s*,\\s*([0-9]+)\\s*,\\s*\\[([0-9,\\s]*)\\]\\s*\\)\\s*;?$").matcher(trigger.attr("onclick").trim());
            if(!call.matches())return;
            String category=call.group(1),part=call.group(2);
            JSONObject cat=streamState.optJSONObject(category),episodes=cat==null?null:cat.optJSONObject(part);
            if(episodes==null)return;
            for(String number:call.group(3).split(",")){
                number=number.trim();if(!number.matches("[0-9]+"))continue;
                JSONObject episode=episodes.optJSONObject(unpad(number));JSONArray entries=episode==null?null:episode.optJSONArray("subtitles");
                if(entries==null)continue;
                for(int i=0;i<entries.length();i++){
                    JSONObject sub=entries.optJSONObject(i);if(sub==null)continue;
                    String id=sub.optString("id"),lang=sub.optString("lang"),name=lang.equals("fa")?"Persian":lang.equals("en")?"English":"";
                    if(!id.matches("[0-9]+")||name.isEmpty())continue;
                    String suffix=" S"+String.format(Locale.ROOT,"%02d",Integer.parseInt(part))+"E"+String.format(Locale.ROOT,"%02d",Integer.parseInt(number))+" "+name+".srt";
                    String target=url("/json/subtitle/"+id+"/"+subtitleParent.replace(" ","%20")+suffix.replace(" ","%20"),false);
                    if(target.isEmpty())continue;
                    sources.put(new JSONObject().put("kind","subtitle").put("label",lang.equals("fa")?"زیرنویس فارسی":"زیرنویس انگلیسی").put("quality",quality).put("language",language(quality)).put("season",season).put("episode",unpad(number)).put("url",target));
                }
            }
        }

        private void addSource(Element item, String quality, String season) throws JSONException {
            String label = clean(item.text());
            String kind = mediaKind(label);
            String literal = literalTmpUrl(item.attr("onclick"));
            Matcher linkList=Pattern.compile("^listLcLNK\\(\\s*[\"\']([^\"\']+)[\"\']\\s*[,)]").matcher(item.attr("onclick").trim());
            if(item.normalName().equals("a")&&label.contains("لیست لینک")&&linkList.find()){
                String listUrl=url(linkList.group(1),false);
                if(!listUrl.isEmpty()){kind="download";literal=listUrl+(listUrl.contains("?")?"&":"?")+"lc=";}
            }
            Element episodeBox = ancestor(item, ".eSbox");
            Element downloadBox=ancestor(item,".eDbox");
            if(kind.isEmpty()&&downloadBox!=null&&item.normalName().equals("a"))kind="download";
            if(episodeBox==null)episodeBox=downloadBox;
            if (kind.isEmpty() && !literal.isEmpty() && episodeBox != null) kind = "stream";
            String target = "";
            if (!literal.isEmpty() && !kind.isEmpty()) target = url(literal, false);
            if (target.isEmpty() && item.normalName().equals("a") && !kind.isEmpty()) {
                String href = item.attr("href");
                if (!href.isEmpty() && !href.startsWith("#")) target = url(href, false);
            }
            if (target.isEmpty()) return;
            // A parent slideToggle/click wrapper is not a stream item.
            if (!literal.isEmpty() && item.select("[onclick]").size() > 1) return;
            String episode = "";
            if (episodeBox != null) {
                Matcher matcher = Pattern.compile("(?:قسمت|episode|ep\\.?)[\\s:._-]*([0-9]+)", Pattern.CASE_INSENSITIVE)
                    .matcher(digits(label));
                if(matcher.find())episode=unpad(matcher.group(1));
                else{matcher.reset(digits(episodeBox.text()));if(matcher.find())episode=unpad(matcher.group(1));}
            }
            String key = kind + "\n" + target + "\n" + season + "\n" + episode + "\n" + quality;
            if (!sourceKeys.add(key)) { sourceElements.add(item); return; }
            sourceElements.add(item);
            String color="";
            if(kind.equals("stream")){
                for(Element styled:item.select("[style]")){
                    Matcher paint=Pattern.compile("(?i)(?:^|;)\\s*background-color\\s*:\\s*(#[0-9a-f]{6}|rgb\\(\\s*[0-9]{1,3}\\s*,\\s*[0-9]{1,3}\\s*,\\s*[0-9]{1,3}\\s*\\))\\s*(?:;|$)").matcher(styled.attr("style"));
                    if(paint.find()){color=paint.group(1);break;}
                }
            }
            JSONObject source=new JSONObject().put("label", label).put("quality", quality).put("language", language(quality + " " + label))
                .put("season", season).put("episode", episode).put("url", target).put("kind", kind).put("color",color);
            JSONObject category=streamState.optJSONObject("main"),part=category==null?null:category.optJSONObject(season),state=part==null?null:part.optJSONObject(episode);
            if(kind.equals("stream")&&state!=null&&state.opt("played") instanceof Boolean)source.put("watched",state.getBoolean("played"));
            sources.put(source);
        }

        private void parseForms() throws JSONException {
            int index = 0;
            for (Element form : main.select("form")) {
                String action = form.attr("action").trim().isEmpty() ? page : url(form.attr("action"), true);
                if (action.isEmpty() || path(action).matches("(?i).*/search/?")) continue;
                boolean advanced = "/archive/advancedSearch/".equals(path(action)) && !"post".equals(lower(form.attr("method")));
                JSONObject hidden = new JSONObject();
                JSONArray fields = new JSONArray();
                for (Element input : form.select("input,select,textarea,button")) {
                    if (input.hasAttr("disabled") || ancestor(input, "fieldset[disabled]") != null) continue;
                    String name = input.attr("name");
                    if (name.isEmpty()) continue;
                    String tag = input.normalName();
                    String type = tag.equals("input") || tag.equals("button") ? lower(input.attr("type")) : tag;
                    if (tag.equals("button") && !type.equals("reset") && !type.equals("button")) type = "submit";
                    else if (type.isEmpty()) type = "text";
                    String value = input.val();
                    if (type.equals("hidden")) { hidden.put(name, value); continue; }
                    if (type.equals("reset") || type.equals("button")) continue;
                    if (type.equals("password") || type.equals("file")) value = "";
                    JSONArray options = new JSONArray();
                    if (tag.equals("select")) {
                        boolean anySelected = input.selectFirst("option[selected]") != null;
                        boolean multiple = input.hasAttr("multiple");
                        int optionIndex = 0;
                        for (Element option : input.select("option")) {
                            options.put(new JSONObject().put("label", clean(option.text())).put("value", option.val())
                                .put("selected", option.hasAttr("selected") || (!anySelected && !multiple && optionIndex == 0)));
                            optionIndex++;
                        }
                    }
                    fields.put(new JSONObject().put("name", name).put("type", type).put("label", advanced ? advancedLabel(form, input) : fieldLabel(form, input))
                        .put("value", value).put("required", input.hasAttr("required")).put("checked", input.hasAttr("checked")).put("options", options));
                }
                String title = "";
                Element heading = form.selectFirst("h1,h2,h3,h4,legend");
                if (heading != null) title = clean(heading.text());
                if (title.isEmpty()) {
                    Element previous = form.previousElementSibling();
                    if (previous != null && previous.normalName().matches("h[1-6]")) title = clean(previous.text());
                }
                if (title.isEmpty()) {
                    Element submit = form.selectFirst("button[type=submit],button:not([type]),input[type=submit]");
                    if (submit != null) title = clean(submit.normalName().equals("input") ? submit.val() : submit.text());
                }
                if (title.isEmpty()) title = form.hasAttr("aria-label") ? clean(form.attr("aria-label")) : "Form";
                String method = lower(form.attr("method")).equals("post") ? "POST" : "GET";
                String enctype = lower(form.attr("enctype"));
                if (!enctype.equals("multipart/form-data") && !enctype.equals("text/plain")) enctype = "application/x-www-form-urlencoded";
                String formId = form.id().isEmpty() ? "form-" + (++index) : form.id();
                forms.put(new JSONObject().put("id", formId).put("action", action).put("method", method).put("enctype", enctype)
                    .put("title", title).put("hidden", hidden).put("fields", fields).put("advancedSearch", advanced));
            }
        }

        private String advancedLabel(Element form, Element input) {
            switch (input.attr("name")) {
                case "genre": return "ژانر";
                case "genre2": return "ژانر ۲";
                case "country": return "کشور";
                case "language": return "زبان";
                case "type": return "دسته";
                case "imdb": return "امتیاز";
                case "subtitle": return "زیرنویس";
                case "dubbed": return "دوبله";
                case "quality": return "کیفیت";
                case "order": return "ترتیب";
                case "from": return "از سال";
                case "to": return "تا سال";
                default: return fieldLabel(form, input);
            }
        }

        private String fieldLabel(Element form, Element input) {
            if (input.normalName().equals("button") && !clean(input.text()).isEmpty()) return clean(input.text());
            if (input.normalName().equals("input") && lower(input.attr("type")).equals("submit") && !clean(input.val()).isEmpty()) return clean(input.val());
            if (!input.id().isEmpty()) for (Element label : form.select("label[for]")) {
                if (label.attr("for").equals(input.id()) && !clean(label.text()).isEmpty()) return clean(label.text());
            }
            Element label = ancestor(input, "label");
            if (label != null && !clean(label.text()).isEmpty()) return clean(label.text());
            Element group = ancestor(input, ".form-group,.formGroup,.field,.control-group");
            if (group != null) {
                label = group.selectFirst("label");
                if (label != null && !clean(label.text()).isEmpty()) return clean(label.text());
            }
            for (String attr : new String[] {"aria-label", "placeholder", "title"}) if (!input.attr(attr).trim().isEmpty()) return clean(input.attr(attr));
            return clean(input.attr("name").replace('_', ' ').replace('-', ' '));
        }

        private void parseComments() throws JSONException {
            Set<String> ids = new LinkedHashSet<String>();
            for (Element comment : main.select("#commentsTop [id^=comment]")) {
                Matcher match = Pattern.compile("^comment[_-]?([0-9]+)$").matcher(comment.id());
                if (!match.matches() || !ids.add(match.group(1))) continue;
                String id = match.group(1);
                Element copy = comment.clone();
                copy.select("[id^=comment],form,.likeDislike,.comment-actions,.reply,.comment-reply-link").remove();
                String author = firstText(copy, ".author,.comment-author,cite,.username,.user-name");
                String date = firstText(copy, "time,.date,.comment-date,.comment-time");
                String body = firstText(copy, ".comment-text,.comment-content,.commentText,.comment-body,.commentBody,.text");
                if (body.isEmpty()) {
                    copy.select(".author,.comment-author,cite,.username,.user-name,time,.date,.comment-date,.comment-time").remove();
                    body = clean(copy.text());
                }
                JSONArray votes = new JSONArray();
                Set<String> actions = new LinkedHashSet<String>();
                for (Element vote : comment.select(".likeDislike[data-id][data-action]")) {
                    String action = vote.attr("data-action");
                    if (!vote.attr("data-id").equals(id) || !action.matches("[A-Za-z0-9_-]{1,40}") || !actions.add(action)) continue;
                    votes.put(new JSONObject().put("id", id).put("action", action).put("label", clean(vote.text()).isEmpty() ? action : clean(vote.text())));
                }
                comments.put(new JSONObject().put("id", id).put("author", author).put("date", date).put("text", body).put("votes", votes));
            }
        }

        private void parseLinks() throws JSONException {
            Set<String> seen = new LinkedHashSet<String>();
            Set<String> pages = new LinkedHashSet<String>();
            String pageSelector=".pagination,.paging,.pager,.page-numbers,.wp-pagenavi";
            for(Element item:main.select("a[href],span,[aria-current=page]")){
                if(ancestor(item,pageSelector)==null)continue;
                if(!item.normalName().equals("a")){
                    if(ancestor(item.parent(),"a[href]")!=null)continue;
                    boolean container=false;for(Element child:item.select("a[href],span"))if(child!=item){container=true;break;}
                    if(container)continue;
                }
                String label=clean(item.text());if(label.isEmpty())label=clean(item.attr("aria-label"));
                if(label.isEmpty())continue;
                boolean current=ancestor(item,".active,.current,[aria-current=page]")!=null;
                boolean disabled=ancestor(item,".disabled,[aria-disabled=true]")!=null;
                String raw=item.attr("href").trim();String target=raw.isEmpty()||raw.startsWith("#")?"":url(raw,true);
                if(!raw.isEmpty()&&!raw.startsWith("#")&&target.isEmpty())continue;
                if(!target.isEmpty()&&target.split("#",2)[0].equals(page.split("#",2)[0]))current=true;
                String identity=label+"|"+target;if(!pages.add(identity))continue;
                pagination.put(new JSONObject().put("title",label).put("url",disabled?"":target).put("current",current).put("disabled",disabled));
            }
            for (Element a : main.select("a[href]")) {
                if (sourceElements.contains(a) || ancestor(a,"#commentsTop,form,.cseason") != null) continue;
                if(ancestor(a,pageSelector)!=null)continue;
                String raw = a.attr("href").trim();
                if (raw.startsWith("#") || raw.isEmpty()) continue;
                String target = url(raw, false);
                if (target.isEmpty()) continue;
                String title = clean(a.text());
                if (title.isEmpty()) title = clean(a.attr("title"));
                if (title.isEmpty()) title = clean(a.attr("aria-label"));
                Element linkImage=a.selectFirst("img");
                if(title.isEmpty()&&linkImage!=null)title=clean(linkImage.attr("alt"));
                if (title.isEmpty()) continue;
                boolean local = sameOrigin(target);
                if (ancestor(a,".pagination,.paging,.pager,.page-numbers,.wp-pagenavi") != null || a.attr("rel").matches("(?i).*(next|prev).*")) {
                    if (local && pages.add(title+"|"+target)) pagination.put(new JSONObject().put("title",title).put("url",target).put("current",target.split("#",2)[0].equals(page.split("#",2)[0])).put("disabled",false));
                    continue;
                }
                if (isPost(target) || isPerson(target)) continue;
                if (!mediaKind(title).isEmpty()) continue;
                String art=local?linkedArtwork(a):"";
                if (seen.add(target)) {
                    links.put(new JSONObject().put("title", title).put("url", target)
                        .put("kind", local ? "page" : "external").put("danger", danger(target, title))
                        .put("image",art));
                } else if(!art.isEmpty()){
                    for(int i=0;i<links.length();i++){
                        JSONObject item=links.optJSONObject(i);
                        if(item!=null&&target.equals(item.optString("url"))&&item.optString("image").isEmpty()){
                            item.put("image",art);
                            break;
                        }
                    }
                }
            }
        }

        private void parseMessagesAndText() throws JSONException {
            Set<String> seen = new LinkedHashSet<String>();
            for (Element message : main.select(".alert,.message,.error,.notice,[role=alert]")) {
                String value = clean(message.text());
                if (value.isEmpty() || !seen.add(value)) continue;
                String classes = lower(message.className());
                String type = classes.contains("danger") || classes.contains("error") ? "error"
                    : classes.contains("success") ? "success" : classes.contains("warning") ? "warning" : "info";
                messages.put(new JSONObject().put("text", value).put("type", type));
            }
            seen.clear();
            for (Element paragraph : main.select("p")) {
                if (ancestor(paragraph,"form,#commentsTop,.cseason,.postMeta,.postInfo,.summary,.story,.description,.entry-content,.alert,.message,.error,.notice") != null) continue;
                String value = clean(paragraph.text());
                if (!value.isEmpty() && seen.add(value)) text.put(value);
            }
        }

        private String url(String raw, boolean localOnly) {
            String target = absolute(raw, origin);
            return localOnly && !sameOrigin(target) ? "" : target;
        }
        private boolean sameOrigin(String target) {
            URI other = uri(target);
            return origin != null && other != null && origin.getHost().equalsIgnoreCase(other.getHost()) && port(origin) == port(other);
        }
        private String linkedArtwork(Element link){
            String artwork=image(link.selectFirst("img,picture source"));
            if(!artwork.isEmpty())return artwork;
            artwork=image(link);
            if(!artwork.isEmpty())return artwork;
            Element inline=link.selectFirst("[style*=background],[data-bg],[data-background-image]");
            artwork=image(inline);
            if(!artwork.isEmpty())return artwork;
            Element tile=link.parent();
            // A sibling image is safe only when this is the tile's only destination.
            if(tile!=null&&!tile.is("main,body,section,nav,header")&&tile.select("a[href]").size()==1){
                artwork=image(tile.selectFirst("img,picture source,[data-bg],[style*=background]"));
            }
            return artwork;
        }

        private String image(Element img) {
            if (img == null) return "";
            for (String attr : new String[]{"data-src","data-lazy-src","data-original","data-thumb","data-image","data-bg","data-background-image","src"}) {
                String candidate = url(img.attr(attr), false);
                if (!candidate.isEmpty()) return candidate;
            }
            for(String attr:new String[]{"data-srcset","srcset"}){
                for(String option:img.attr(attr).split(",")){
                    String candidate=url(option.trim().split("\\s+",2)[0],false);
                    if(!candidate.isEmpty())return candidate;
                }
            }
            Matcher background=Pattern.compile("(?i)url\\(\\s*['\"]?([^'\"\\s)]+)").matcher(img.attr("style"));
            return background.find()?url(background.group(1),false):"";
        }
    }

    private static String absolute(String raw, URI base) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String value = raw.trim();
        if (value.matches("(?s).*[\\x00-\\x20\\x7f\\\\].*")) return "";
        try {
            URI candidate = new URI(value);
            if (!candidate.isAbsolute()) {
                if (base == null) return "";
                candidate = base.resolve(candidate);
            }
            if (!"https".equalsIgnoreCase(candidate.getScheme()) || candidate.getHost() == null || candidate.getRawUserInfo() != null) return "";
            return candidate.toString();
        } catch (Exception ignored) { return ""; }
    }
    private static URI uri(String value) {
        try { URI uri = new URI(value); return uri.getHost() == null ? null : uri; }
        catch (Exception ignored) { return null; }
    }
    private static int port(URI uri) { return uri.getPort() == -1 ? 443 : uri.getPort(); }
    private static String path(String value) { URI uri = uri(value); return uri == null ? "" : uri.getPath(); }
    private static String lower(String value) { return value.toLowerCase(Locale.ROOT); }
    private static String clean(String value) { return value == null ? "" : value.replace('\u00a0',' ').replaceAll("\\s+", " ").trim(); }
    private static Element ancestor(Element e, String selector) {
        for (Element p=e; p!=null; p=p.parent()) if (p.is(selector)) return p;
        return null;
    }
    private static String firstText(Element root, String selector) {
        Element element = root.selectFirst(selector);
        return element == null ? "" : clean(element.text());
    }
    private static boolean isPost(String url) { return path(url).matches("(?i)^/post/.*"); }
    private static boolean isPerson(String url) {
        URI target=uri(url);
        if(target==null)return false;
        String p=target.getPath();
        if(p.matches("(?i)^/(?:archive/)?(?:person|people|artists?|actors?|actress|actresses|directors?|cast)/[^/]+(?:/.*)?$"))return true;
        String query=target.getRawQuery();
        return query!=null&&p.matches("(?i)^/archive/(?:advancedSearch|search)/?$")
            &&Pattern.compile("(?i)(?:^|&)(?:actors?|directors?|cast|person|artist)=[^&]+").matcher(query).find();
    }
    private static boolean equalPage(String a, String b) {
        return a.replaceAll("[?#].*$", "").replaceAll("/+$", "").equals(b.replaceAll("[?#].*$", "").replaceAll("/+$", ""));
    }
    private static String id(String target) {
        Matcher typed=Pattern.compile("/post/(?:film|series)/([^/]+)", Pattern.CASE_INSENSITIVE).matcher(path(target));
        if (typed.find()) return typed.group(1);
        Matcher matcher=Pattern.compile("/(?:post|person|people|actor|director)/([^/]+)").matcher(path(target));
        return matcher.find() ? matcher.group(1) : "";
    }
    private static String slugTitle(String target) {
        String path=path(target).replaceAll("/+$", "");
        return clean(path.substring(path.lastIndexOf('/')+1).replace('-', ' ').replace('_', ' '));
    }
    private static String seriesKind(Element card) {
        String markers=lower(card.className()+" "+card.attr("data-type")+" "+card.text());
        return markers.contains("series") || markers.contains("سریال") ? "series" : "film";
    }
    private static String seasonId(Element season) {
        Matcher matcher=Pattern.compile("^cseason_([0-9]+)$").matcher(digits(season.id()));
        return matcher.matches() ? unpad(matcher.group(1)) : "";
    }
    private static String digits(String s) {
        StringBuilder result=new StringBuilder();
        for (int i=0;i<s.length();i++) { char c=s.charAt(i); int n=Character.digit(c,10); result.append(n>=0?(char)('0'+n):c); }
        return result.toString();
    }
    private static String unpad(String s) { return s.replaceFirst("^0+(?!$)", ""); }
    private static String language(String text) {
        String low=lower(text);
        if (text.contains("فارسی") || text.contains("دوبله") || low.contains("persian") || low.contains("farsi")) return "فارسی";
        if (low.contains("english") || text.contains("انگلیسی")) return "English";
        return "";
    }
    private static String mediaKind(String text) {
        String low=lower(text);
        if (text.contains("زیرنویس") || low.contains("subtitle")) return "subtitle";
        if (text.contains("صوت") || low.contains("audio")) return "audio";
        if (text.contains("پخش آنلاین") || text.contains("پخش انلاین") || low.contains("stream") || low.contains("watch online") || low.equals("play")) return "stream";
        if (text.contains("دانلود") || low.contains("download")) return "download";
        return "";
    }
    private static boolean loginPath(String target) { return path(target).matches("(?i).*/(?:login|signin|sign-in)/?"); }
    private static boolean danger(String target, String title) {
        return lower(path(target)).matches(".*(?:logout|signout|delete|remove).*" ) || title.contains("خروج") || lower(title).contains("delete");
    }

    /** Finds a literal assignment in code context; expressions/comments/string contents are never evaluated. */
    private static String literalTmpUrl(String script) {
        for (int i=0;i<script.length();) {
            char c=script.charAt(i);
            if (c=='\'' || c=='"' || c=='`') { i=skipQuoted(script,i); continue; }
            if (c=='/' && i+1<script.length() && script.charAt(i+1)=='/') { int n=script.indexOf('\n',i+2); i=n<0?script.length():n+1; continue; }
            if (c=='/' && i+1<script.length() && script.charAt(i+1)=='*') { int n=script.indexOf("*/",i+2); i=n<0?script.length():n+2; continue; }
            if (script.startsWith("tmpURL",i) && (i==0 || !Character.isJavaIdentifierPart(script.charAt(i-1)))
                && (i+6==script.length() || !Character.isJavaIdentifierPart(script.charAt(i+6)))) {
                int p=i+6; while(p<script.length() && Character.isWhitespace(script.charAt(p)))p++;
                if(p>=script.length() || script.charAt(p)!='=') { i+=6; continue; }
                p++; while(p<script.length() && Character.isWhitespace(script.charAt(p)))p++;
                if(p>=script.length() || (script.charAt(p)!='\'' && script.charAt(p)!='"')) { i+=6; continue; }
                char quote=script.charAt(p++); StringBuilder value=new StringBuilder(); boolean valid=true,closed=false;
                while(p<script.length()) {
                    char ch=script.charAt(p++);
                    if(ch==quote){closed=true;break;}
                    if(ch=='\\') {
                        if(p>=script.length()){valid=false;break;}
                        char escaped=script.charAt(p++);
                        if(escaped=='\\'||escaped=='\''||escaped=='"'||escaped=='/')value.append(escaped);
                        else if(escaped=='u'||escaped=='x') {
                            int count=escaped=='u'?4:2;
                            if(p+count>script.length()){valid=false;break;}
                            try { value.append((char)Integer.parseInt(script.substring(p,p+count),16)); p+=count; }
                            catch(NumberFormatException ex){valid=false;break;}
                        } else {valid=false;break;}
                    } else value.append(ch);
                }
                while(p<script.length() && Character.isWhitespace(script.charAt(p)))p++;
                if(valid && closed && (p==script.length() || script.charAt(p)==';')) return value.toString();
                i=Math.max(p,i+6); continue;
            }
            i++;
        }
        return "";
    }
    private static int skipQuoted(String script,int offset) {
        char quote=script.charAt(offset++);
        while(offset<script.length()) { char c=script.charAt(offset++); if(c=='\\' && offset<script.length())offset++; else if(c==quote)break; }
        return offset;
    }
}
