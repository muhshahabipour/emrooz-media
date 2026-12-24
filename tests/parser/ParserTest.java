import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.json.JSONArray;
import org.json.JSONObject;

/** Synthetic, credential-free fixtures for the public parser contract. */
public final class ParserTest {
    private static final String BASE = "https://rooz.example/post/42/example/";
    private static int assertions;

    private static JSONObject parse(String body) throws Exception {
        return parse(body, BASE);
    }
    private static JSONObject parse(String body, String pageUrl) throws Exception {
        Class<?> parser;
        try { parser = Class.forName("com.personal.rozplaytv.SiteParser"); }
        catch (ClassNotFoundException e) { throw new AssertionError("SiteParser implementation is missing"); }
        Method method = parser.getMethod("parse", String.class, String.class);
        try { return (JSONObject) method.invoke(null, body, pageUrl); }
        catch (InvocationTargetException e) { throw new AssertionError("Parser threw", e.getCause()); }
    }
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private static JSONObject first(JSONObject page, String key) throws Exception {
        return page.getJSONArray(key).getJSONObject(0);
    }
    private static String wrap(String html) {
        return "<html><head><title>ROOZ catalog</title></head><body><div class=content><div>" + html
            + "</div><div class=sidebar><a href='/post/999/sidebar/'><img src='/side.jpg'></a></div></div></body></html>";
    }
    private static void advancedSearch() throws Exception {
        JSONObject result=parse(wrap("<form id=collapseAdvancedSearch action='/archive/advancedSearch/' method=get>"
            +"<span>دسته</span><select name=type><option value=both>همه</option><option selected value=series>سریال</option></select>"
            +"<span>سال</span><input name=from value=2020><input name=to value=2026><button type=submit>جستجو</button></form>"),
            "https://rooz.example/archive/advancedSearch/2/?type=series&from=2020&to=2026");
        JSONObject form=first(result,"forms");
        check(form.optBoolean("advancedSearch"),"Official advanced GET form is identified on result pages");
        check(form.getString("action").endsWith("/archive/advancedSearch/"),"Submitting from page two starts a new search");
        JSONArray fields=form.getJSONArray("fields");
        check(fields.getJSONObject(0).getString("label").equals("دسته"),"The category label is remote-friendly");
        check(fields.getJSONObject(0).getJSONArray("options").getJSONObject(1).getBoolean("selected"),"Server-selected category survives the next page");
        check(fields.getJSONObject(1).getString("value").equals("2020"),"The current year range is preserved");
    }
    private static void catalog() throws Exception {
        JSONObject p = parse(wrap("<article><a href='/post/1/first/'><img data-src='/one.jpg'></a>"
            + "<div class=postMeta><h3><a href='/post/1/first/'>First &lt;img src=x onerror=bad&gt;</a></h3>"
            + "<span class=genre>Drama</span></div></article>"
            + "<article><a href='/post/2/image-only-film/'><img src='/two.jpg'></a></article>"
            + "<article><div class=postMeta><h3><a href='https://external.example/post/3/'>External</a></h3></div></article>"
            + "<a href='javascript:alert(1)'>Bad</a>"));
        check(p.getJSONArray("cards").length() == 2, "Only main-content, same-origin cards are included");
        JSONObject a = first(p, "cards");
        check(a.getString("title").equals("First <img src=x onerror=bad>"), "Encoded title stays plain text, never active markup");
        check(a.getString("image").equals("https://rooz.example/one.jpg"), "Lazy card images resolve");
        check(a.getString("id").equals("1"), "Post numeric ID");
        check(p.getJSONArray("cards").getJSONObject(1).getString("title").equals("image only film"), "Image-only title falls back to slug");
        check(p.toString().indexOf("javascript:") < 0, "Unsafe URLs are absent");
        check(p.getString("url").equals(BASE), "Page URL preserved");
    }
    private static void emptyAndLogin() throws Exception {
        JSONObject p = parse(wrap("<p>No results.</p>"));
        String[] arrays = {"cards","sources","seasons","forms","links","comments","messages","text","pagination"};
        for (String key : arrays) check(p.get(key) instanceof JSONArray, key + " is always an array");
        check(p.getJSONArray("cards").length()==0 && p.getJSONArray("sources").length()==0, "Empty state is real");
        check(p.getJSONObject("detail").length()==0, "No fabricated detail");
        check(!p.getBoolean("requiresLogin"), "Ordinary empty state does not require login");
        p = parse("<form action='/login/' method='post'><label for=u>Username</label><input id=u name=username>"
            + "<input name=password type=password value='must-not-survive'><button>ورود</button></form>");
        check(p.getBoolean("requiresLogin"), "Password/login form is detected outside content wrapper");
        check(first(p,"forms").getJSONArray("fields").getJSONObject(1).getString("value").isEmpty(), "Passwords never returned");
        check(parse("").getJSONArray("cards").length()==0, "Empty HTML accepted");
    }
    private static void filmSources() throws Exception {
        JSONObject p = parse(wrap("<div class=postMeta><h2>Example film</h2></div><div class=summary>A <b>plain</b> summary<script>bad()</script></div>"
            + "<button class='watchlist btn-warning' value='42' value2='watch'>Watch</button>"
            + "<button class=watchlist value='42' value2='favorite'>Favorite</button>"
            + "<button class='watchlist btn-warning' value='42' value2='watched'>Watched</button>"
            + "<div class=cseason id=cseason_1><div><div class=dlbox-color>1080p WEB-DL <span>فارسی</span></div>"
            + "<div class=boxtoggle><div onclick='slideToggle()'>Toggle</div>"
            + "<a onclick=\"tmpURL = 'https://media.example/film.mp4?token=fixture&amp;x=1'; player();\">پخش آنلاین</a>"
            + "<a href='https://media.example/film.mkv'>دانلود</a>"
            + "<a href='/subtitles/42.srt'>زیرنویس فارسی</a>"
            + "<a onclick=\"tmpURL = 'https://media.example/' + dynamic;\">پخش آنلاین</a>"
            + "<a onclick=\"tmpURL = 'javascript:bad()';\">پخش آنلاین</a>"
            + "</div></div></div>"));
        check(p.getJSONArray("sources").length()==3, "Literal stream, download and subtitle only");
        JSONObject source = first(p,"sources");
        check(source.getString("url").equals("https://media.example/film.mp4?token=fixture&x=1"), "Opaque literal URL retained");
        check(source.getString("quality").contains("1080"), "Quality inherited from group");
        check(source.getString("language").contains("فارسی"), "Language inherited from group");
        check(source.getString("kind").equals("stream"), "Film stream kind");
        check(source.has("season") && source.has("episode") && source.has("label"), "Every source has metadata keys");
        JSONObject detail=p.getJSONObject("detail");
        check(detail.getString("kind").equals("film"), "Film detail kind");
        check(detail.getString("summary").equals("A plain summary"), "Summary strips executable HTML");
        check(detail.getJSONObject("watch").getBoolean("watch") && detail.getJSONObject("watch").getBoolean("watched"), "Selected watch states");
        check(!detail.getJSONObject("watch").getBoolean("favorite"), "Unselected watch state");
    }
    private static void seriesSources() throws Exception {
        JSONObject p = parse(wrap("<div class=postMeta><h2>Example series</h2></div><select id=cseason>"
            + "<option value=1>فصل اول</option><option value=2>فصل دوم</option></select>"
            + "<div class=cseason id=cseason_2><div><div class=dlbox-color>720p English 45min</div><div class=boxtoggle>"
            + "<div class=eSbox><span>قسمت ۰۱</span><a onclick=\"tmpURL='https://media.example/e1.mp4';show();\">پخش آنلاین</a></div>"
            + "<div class=eSbox><span>قسمت 02</span><a onclick=\"tmpURL=&#34;https://media.example/e2.mp4&#34;;show();\">پخش آنلاین</a></div>"
            + "</div></div></div>"));
        check(p.getJSONArray("sources").length()==2, "Episode streams found");
        check(first(p,"sources").getString("season").equals("2"), "Container season identified");
        check(first(p,"sources").getString("episode").equals("1"), "Persian episode digits normalized");
        check(p.getJSONArray("sources").getJSONObject(1).getString("episode").equals("2"), "Latin episode digits normalized");
        check(p.getJSONArray("seasons").length()==2 && first(p,"seasons").getString("label").equals("فصل اول"), "Season labels preserved");
        check(p.getJSONObject("detail").getString("kind").equals("series"), "Series detail identified");
    }
    private static void forms() throws Exception {
        JSONObject p=parse(wrap("<form action='/search/'><input name=s></form><h2>Account options</h2>"
            + "<form id=account method=post enctype='multipart/form-data'><input type=hidden name=nonce value=fixture>"
            + "<label for=email>Email address</label><input id=email name=email type=email required value='x@example.test'>"
            + "<div class=form-group><label>Display name</label><input name=display_name value='Sam'></div>"
            + "<input type=password name=password value=secret><label><input type=checkbox name=public checked>Public profile</label>"
            + "<select name=language><option value=en selected>English</option><option value=fa>فارسی</option></select>"
            + "<textarea name=content>Hello &lt;b&gt;text&lt;/b&gt;</textarea><input type=file name=avatar><button>Save changes</button></form>"
            + "<form action='https://external.example/collect' method=post><input name=secret></form>"
            + "<form action='javascript:bad()'><input name=bad></form>"));
        check(p.getJSONArray("forms").length()==1,"Search, offsite and unsafe forms excluded");
        JSONObject form=first(p,"forms");
        check(form.getString("action").equals(BASE),"Missing form action uses current page");
        check(form.getString("method").equals("POST"),"Method normalized");
        check(form.getString("enctype").equals("multipart/form-data"),"Enctype retained");
        check(form.getJSONObject("hidden").getString("nonce").equals("fixture"),"Hidden values separate");
        JSONArray fields=form.getJSONArray("fields");
        check(fields.length()==7,"Visible fields exclude hidden and unnamed submit button");
        check(fields.getJSONObject(0).getString("label").equals("Email address"),"Associated label");
        check(fields.getJSONObject(1).getString("label").equals("Display name"),"Form-group label");
        check(fields.getJSONObject(2).getString("value").equals(""),"Password blank");
        check(fields.getJSONObject(3).getBoolean("checked"),"Checkbox selected state");
        check(fields.getJSONObject(4).getJSONArray("options").getJSONObject(0).getBoolean("selected"),"Select option selected state");
        check(fields.getJSONObject(5).getString("value").equals("Hello <b>text</b>"),"Textarea is plain text");
        check(fields.getJSONObject(6).getString("value").isEmpty(),"File field value cannot contain local path");
        check(form.getString("title").length()>0,"Form has visible title");
    }
    private static void commentsAndNavigation() throws Exception {
        JSONObject p=parse(wrap("<div id=commentsTop><div id=comments><div id=comment12><span class=author>Alice</span>"
            + "<time>2026-01-02</time><div class=comment-text>Good <b>film</b><script>evil()</script></div>"
            + "<a class=likeDislike data-id=12 data-action=like>Like</a>"
            + "<a class=likeDislike data-id=12 data-action=dislike>Dislike</a></div>"
            + "<div id=comment13><cite>Bob</cite><div class=comment-content>Reply</div></div></div></div>"
            + "<div class=pagination><a href='/page/2/'>Next</a><a href='https://external.example/page/3/'>Offsite</a></div>"
            + "<a href='/genre/drama/'>Drama</a><a href='https://external.example/about'>About elsewhere</a>"
            + "<a href='/logout/'>Log out</a><div class='alert alert-danger'>Server rejected request</div><p>Available pages</p>"));
        check(p.getJSONArray("comments").length()==2,"Numeric comments without wrapper duplicates");
        JSONObject c=first(p,"comments");
        check(c.getString("id").equals("12") && c.getString("author").equals("Alice"),"Comment identity");
        check(c.getString("text").equals("Good film"),"Public comment text only");
        check(c.getJSONArray("votes").length()==2 && c.getJSONArray("votes").getJSONObject(0).getString("action").equals("like"),"Observed vote actions");
        check(p.getJSONArray("pagination").length()==1,"Pagination only same origin");
        boolean external=false, logout=false;
        JSONArray links=p.getJSONArray("links");
        for(int i=0;i<links.length();i++) {JSONObject l=links.getJSONObject(i); if(l.getString("kind").equals("external"))external=true; if(l.getString("url").contains("logout"))logout=l.getBoolean("danger");}
        check(external,"External HTTPS is identified as external, never page action");
        check(logout,"Logout action marked dangerous");
        check(first(p,"messages").getString("type").equals("error"),"Real server error message preserved");
    }
    private static void episodeOnlyAndAccountChange() throws Exception {
        JSONObject p=parse(wrap("<div class=postMeta><h2>Series</h2></div><div class=cseason id=cseason_3><div>"
            + "<div class=dlbox-color>480p</div><div class=boxtoggle><div class=eSbox>"
            + "<a onclick=\"tmpURL='https://media.example/episode.mp4';openPlayer();\">قسمت ۰۳</a>"
            + "</div></div></div></div>"));
        check(p.getJSONArray("sources").length()==1,"Episode-only literal stream is actionable");
        check(first(p,"sources").getString("episode").equals("3"),"Episode-only number detected");
        check(first(p,"sources").getString("kind").equals("stream"),"Episode-only stream kind");
        p=parse(wrap("<form action='/user/password/' method=post><input name=username value=fixture-user>"
            + "<input type=password name=password><input type=password name=npassword><input type=password name=npassword2>"
            + "<button>Change password</button></form>"));
        check(!p.getBoolean("requiresLogin"),"Password change form is not a login wall");
        p=parse(wrap("<form action='/user/login/' method=post><input name=mobile><button>ورود</button></form>"));
        check(p.getBoolean("requiresLogin"),"Mobile login action detected");
        p=parse(wrap("<form method=post><input name=mobile><button>ورود</button></form>"));
        check(p.getBoolean("requiresLogin"),"Mobile-only login step detected");
    }
    private static void defensiveEdges() throws Exception {
        JSONObject p=parse(wrap("<form action='/user/register/'><input name=email><input type=password name=password>"
            + "<button>Create account</button></form>"));
        check(!p.getBoolean("requiresLogin"),"Account registration is not a login wall");
        p=parse(wrap("<form action='https://external.example/login/'><input name=username><input type=password name=password></form>"));
        check(!p.getBoolean("requiresLogin"),"Offsite form cannot create an official login wall");
        p=parse(wrap("<div class=cseason id=cseason_1><div><div class=dlbox-color>720p</div><div class=boxtoggle>"
            + "<a onclick=\"/* tmpURL='https://media.example/fake.mp4'; */ toggle();\">پخش آنلاین</a>"
            + "<a onclick=\"alert(&#34;tmpURL='https://media.example/fake.mp4';&#34;);\">پخش آنلاین</a>"
            + "<a onclick=\"tmpURL='https:\\/\\/media.example\\/escaped.mp4';player();\">پخش آنلاین</a>"
            + "<a href='http://media.example/insecure.mp4'>دانلود</a>"
            + "<a href='https://name:password@media.example/private.mp4'>دانلود</a>"
            + "</div></div></div>"));
        check(p.getJSONArray("sources").length()==1,"Only real code-context, safe HTTPS literal accepted");
        check(first(p,"sources").getString("url").equals("https://media.example/escaped.mp4"),"Escaped slash literal decoded without JS execution");
    }
    private static void reviewPasswordIntent() throws Exception {
        JSONObject p=parse(wrap("<form action='/user/password/'><input name=email>"
            + "<input type=password name=password autocomplete=new-password><button>Save password</button></form>"));
        check(!p.getBoolean("requiresLogin"),"Standard new-password autocomplete is account intent");
        p=parse(wrap("<form action='/user/password/'><input name=email><input type=password name=credential>"
            + "<button>Save password</button></form>"));
        check(!p.getBoolean("requiresLogin"),"Account password action outweighs generic credential heuristic");
        p=parse(wrap("<form><input name=username><input type=password name=credential autocomplete='section-account new-password'>"
            + "<button>Save password</button></form>"), "https://rooz.example/user/settings/");
        check(!p.getBoolean("requiresLogin"),"Autocomplete token works on account route with implicit action");
        p=parse(wrap("<form><input name=email><input type=password name=firstCredential><input type=password name=secondCredential>"
            + "<button>Save password</button></form>"));
        check(!p.getBoolean("requiresLogin"),"Multiple password fields indicate password creation/change");
        p=parse(wrap("<form><input name=username><input type=password name=credential autocomplete=current-password>"
            + "<button>Sign in</button></form>"));
        check(p.getBoolean("requiresLogin"),"Current-password generic login remains detected");
    }
    private static void reviewNamedSubmitters() throws Exception {
        JSONObject p=parse(wrap("<form method=post><input name=content><button type=submit name=operation value=save>Save changes</button>"
            + "<button name=operation value=preview>Preview</button><input type=submit name=alternative value=Publish>"
            + "<button type=reset name=reset value=clear>Reset</button><button type=button name=helper value=help>Help</button>"
            + "<button type=submit name=disabled value=never disabled>Disabled</button></form>"));
        JSONArray fields=first(p,"forms").getJSONArray("fields");
        check(fields.length()==4,"Preserves named button/default/input submitters, excludes reset/plain/disabled buttons");
        JSONObject save=fields.getJSONObject(1), preview=fields.getJSONObject(2), publish=fields.getJSONObject(3);
        check(save.getString("type").equals("submit") && save.getString("name").equals("operation") && save.getString("value").equals("save"),"Explicit named submitter retained");
        check(save.getString("label").equals("Save changes"),"Submitter uses visible button label");
        check(preview.getString("type").equals("submit") && preview.getString("value").equals("preview"),"Default button is submitter");
        check(preview.getString("label").equals("Preview"),"Default button keeps visible label");
        check(publish.getString("type").equals("submit") && publish.getString("value").equals("Publish"),"Named input submit retained");
        check(!save.getBoolean("checked") && !preview.getBoolean("checked"),"Parser does not preselect or combine alternate submitters");
        check(!first(p,"forms").getJSONObject("hidden").has("operation"),"Submitter choices never become always-submitted hidden defaults");
    }
    private static void reviewDetailWatchScope() throws Exception {
        JSONObject p=parse(wrap("<article><div class=postMeta><h2>Current detail</h2></div>"
            + "<button class='watchlist btn-warning' value=42 value2=watch>Watch current</button>"
            + "<button class=watchlist value=42 value2=favorite>Favorite current</button>"
            + "<button class=watchlist value=42 value2=watched>Watched current</button></article>"
            + "<section><h3>Related</h3><button class=watchlist value=7 value2=watch>Watch related</button>"
            + "<button class='watchlist btn-warning' value=7 value2=favorite>Favorite related</button>"
            + "<button class='watchlist btn-warning' value=7 value2=watched>Watched related</button></section>"));
        JSONObject detail=p.getJSONObject("detail"), watch=detail.getJSONObject("watch");
        check(detail.getString("id").equals("42"),"Related watch control cannot replace current detail ID");
        check(watch.getBoolean("watch"),"Related unselected control cannot clear current watch state");
        check(!watch.getBoolean("favorite") && !watch.getBoolean("watched"),"Related selected controls cannot alter current states");
        p=parse(wrap("<div class=postMeta><h2>Current detail</h2></div>"
            + "<button class='watchlist btn-warning' value=7 value2=watch>Related only</button>"));
        check(p.getJSONObject("detail").getString("id").equals("42") && !p.getJSONObject("detail").getJSONObject("watch").getBoolean("watch"),"Absent current controls stay false without borrowing related ID");
        for (String kind : new String[] {"film", "series"}) {
            p=parse(wrap("<div class=postMeta><h2>Typed detail route</h2></div>"
                + "<button class='watchlist btn-warning' value=42 value2=favorite>Current favorite</button>"
                + "<button class='watchlist btn-warning' value=7 value2=watch>Related watch</button>"),
                "https://rooz.example/post/"+kind+"/42/fixture/");
            check(p.getJSONObject("detail").getString("id").equals("42"),"Typed post route extracts numeric detail identity");
            watch=p.getJSONObject("detail").getJSONObject("watch");
            check(watch.getBoolean("favorite") && !watch.getBoolean("watch"),"Typed route matches only current item watch controls");
        }
    }
    private static void reportedCardAndBookmarkBugs() throws Exception {
        JSONObject p=parse(wrap("<div class=feed><div class=carousel><a href='/post/film/1/one/'><img src='/img/752-423/a.webp' width=752 height=423></a><a href='/post/film/2/two/'><img src='/img/752-423/b.webp'></a></div>"
          +"<article class=postMeta><a href='/post/film/1/one/'><img src='/img/177-266/a-poster.webp' width=177 height=266></a><h3><a href='/post/film/1/one/'>Correct one</a></h3></article></div>"));
        JSONArray cards=p.getJSONArray("cards");JSONObject first=cards.getJSONObject(0),second=cards.getJSONObject(1);
        check(second.getString("title").equals("two"),"Image-only adjacent card must not borrow another title");
        check(second.getString("url").endsWith("/2/two/"),"Image-only click target retains its own identity");
        check(first.getString("image").endsWith("/a-poster.webp"),"Portrait poster replaces earlier landscape card image");
        check(first.getString("heroImage").endsWith("/a.webp"),"Landscape hero remains separate from poster");
        p=parse(wrap("<div id=filmList><div class='ty-compact-list watchList favoriteList'><a href='/post/film/1/one/'><img src='/img/120-173/a.webp' alt='One'></a></div></div>"
          +"<div id=seriesList><div class='ty-compact-list watchedList'><a href='/post/series/2/two/'><img src='/img/120-173/b.webp' alt='Two'></a></div></div>"),"https://rooz.example/user/watchlist/");
        check(p.getJSONObject("watchlist").getBoolean("available"),"Server watchlist containers expose app filters");
        cards=p.getJSONArray("cards");check(cards.getJSONObject(1).getString("kind").equals("series"),"Series kind derives from target route");
        check(cards.getJSONObject(0).getJSONArray("lists").toString().equals("[\"watch\",\"favorite\"]"),"Actual server memberships retained");
        check(cards.getJSONObject(1).getJSONArray("lists").toString().equals("[\"watched\"]"),"Watched-only membership never invented as watch");
    }
    private static void homeGroupsAndCarousel() throws Exception {
        JSONObject p=parse(wrap("<div id=homeslider><div class=carousel-inner><a class=carousel-item href='/post/film/2/two/'><img src='/img/752-423/b.webp'></a><a class=carousel-item href='/post/film/1/one/'><img src='/img/752-423/a.webp'></a></div></div>"
            +"<section><div><h2>فیلم های برگزیده</h2><a href='/archive/featured/'>بیشتر</a></div><div><a href='/post/film/1/one/'><img src='/img/156-234/a.webp'></a></div></section>"
            +"<section><div><h2>مشاهدات اخیر پخش آنلاین</h2></div><div><a href='/post/film/2/two/'><img src='/img/156-234/b.webp'></a></div></section>"
            +"<section><div><h2>سریال های بروز شده</h2><a href='/archive/series/'>بیشتر</a></div><div><a href='/post/series/3/three/'><img src='/img/373-67/c.webp'>قسمت ۰۲ فصل دوم</a></div></section>"
            +"<article class=postMeta><h3><a href='/post/film/1/one/'>Real title one</a></h3><a href='/post/film/1/one/'><img src='/img/177-266/a.webp'></a></article>"),"https://rooz.example/");
        JSONArray featured=p.getJSONArray("featured"),groups=p.getJSONArray("sections");
        check(featured.length()==2&&featured.getJSONObject(0).getString("id").equals("2"),"Carousel follows actual homeslider order, not card order");
        check(featured.getJSONObject(1).getString("title").equals("Real title one"),"Carousel title correlates with actual post link");
        check(featured.getJSONObject(1).getString("heroImage").contains("752-423"),"Carousel keeps real banner art");
        check(groups.length()==3,"All three real home shelves retained separately");
        check(groups.getJSONObject(1).getJSONArray("cards").getJSONObject(0).getString("heroImage").isEmpty(),"Recent shelf never inherits a different-occurrence carousel banner over its own portrait");
        check(groups.getJSONObject(0).getString("id").equals("featured-films")&&groups.getJSONObject(1).getString("id").equals("recent-streams")&&groups.getJSONObject(2).getString("id").equals("updated-series"),"Home shelf order retained");
        check(groups.getJSONObject(0).getString("moreUrl").endsWith("/archive/featured/"),"More link comes from server header");
        JSONObject series=groups.getJSONObject(2).getJSONArray("cards").getJSONObject(0);
        check(series.getString("image").contains("373-67")&&series.getString("subtitle").contains("۰۲"),"Series row retains its own banner and episode");
        check(p.getJSONArray("cards").getJSONObject(1).getBoolean("catalog"),"Feed membership distinguished from home shelves");
        p=parse(wrap("<article><a href='/post/film/9/plain/'><img src='/img/1-2/x.webp'></a></article>"));
        check(p.getJSONArray("featured").length()==0&&p.getJSONArray("sections").length()==0,"Missing home content never fabricated from general cards");
    }
    private static void homeListAndPagination() throws Exception {
        JSONObject p=parse(wrap("<nav><a href='/wrong/'>Menu</a></nav><nav class=pagination><ul>"
            +"<li class=disabled><a href='#'>قبلی</a></li><li class=active><span>۱</span></li>"
            +"<li><a href='/archive/category/new-films/?page=2'>۲</a></li>"
            +"<li><a rel=next href='/archive/category/new-films/?page=2'>بعدی</a></li></ul></nav>"
            +"<article class=postMeta><h3><a href='/post/film/8/eight/'>Eight</a></h3><span class=genre>Drama 2026</span><div class=summary>Own synopsis</div></article>"
            +"<article class=postMeta><h3><a href='/post/film/7/seven/'>Seven</a></h3><div class=summary>Other synopsis</div></article>"),"https://rooz.example/");
        JSONArray pages=p.getJSONArray("pagination");
        check(pages.length()==4,"Pagination nav survives and keeps distinct next/page links");
        check(pages.getJSONObject(0).getBoolean("disabled"),"Disabled previous has no fabricated URL");
        check(pages.getJSONObject(1).getBoolean("current"),"Non-link active page retained");
        check(pages.getJSONObject(2).getString("url").equals("https://rooz.example/archive/category/new-films/?page=2"),"Exact server pagination target retained");
        check(p.getJSONArray("links").toString().indexOf("/wrong/")<0,"Ordinary navigation stays excluded");
        JSONObject card=first(p,"cards");check(card.getString("summary").equals("Own synopsis"),"List synopsis belongs to same post");
        check(card.getInt("catalogOrder")==0&&p.getJSONArray("cards").getJSONObject(1).getInt("catalogOrder")==1,"Main feed keeps its own order");
    }
    private static void queryPagination() throws Exception {
        JSONObject p=parse(wrap("<nav class=pagination><a href='?page=1'>۱</a><a href='?page=2'>۲</a><a href='?page=3'>۳</a></nav>"),"https://rooz.example/archive/?page=2");
        JSONArray pages=p.getJSONArray("pagination");
        check(!pages.getJSONObject(0).getBoolean("current")&&pages.getJSONObject(1).getBoolean("current")&&!pages.getJSONObject(2).getBoolean("current"),"Only identical query page is active; other numbered pages remain interactive");
    }
    private static void releaseExtras() throws Exception {
        JSONObject p=parse(wrap("<div class=cseason><div><div class=dlbox-color>BluRay 1080p زبان اصلی 2:30:00 3.25 GB Master</div><div class=boxtoggle>"
            +"<a href='/movie.mkv'>دانلود مستقیم</a><a href='/json/static/img/shots/example.jpg'>نمونه کیفیت</a>"
            +"<a href='/subscene/subtitles/example/'>سایر زیرنویس ها</a></div></div></div>"));
        JSONObject source=first(p,"sources");
        check(source.getString("sampleImage").equals("https://rooz.example/json/static/img/shots/example.jpg"),"Release sample art retains its own static URL");
        check(source.getString("subtitlePageUrl").endsWith("/subscene/subtitles/example/"),"Subtitle directory stays a page action, never downloaded as subtitle bytes");
        check(p.getJSONArray("sources").length()==1,"Only real download is a media source");
    }
    private static void sessionMarker() throws Exception {
        JSONObject p=parse(wrap("<p>Catalog</p>")+"<aside><a href='/user/logout/'>خروج</a></aside>","https://rooz.example/");
        check(p.getString("authState").equals("authenticated"),"Session marker captured before sidebar pruning");
        p=parse(wrap("<p>Catalog</p>")+"<aside><a href='/user/login/'>ورود</a></aside>","https://rooz.example/");
        check(p.getString("authState").equals("guest"),"Explicit sign-in marker identifies guest session");
        p=parse(wrap("<p>Catalog</p><a href='https://evil.example/user/logout/'>Fake</a>"));
        check(p.getString("authState").equals("unknown"),"Unrelated or missing marker never invents a signed-in session");
    }
    private static void richHomeFeed() throws Exception {
        JSONObject p=parse(wrap("<div class=postMeta><a href='/post/film/8/eight/'><img src='/img/177-266/eight.jpg'></a><div class=col-9><h3><a href='/post/film/8/eight/'>Eight</a></h3><div class=col-12>۱۰۵ دقیقه</div><div class=col-12>۸ از ۱۰ با ۳۰۰ رای</div><div class=col-12>ژانر : <a>Drama</a><a>Mystery</a></div><div class=col-12>کشور : Example</div><div class=col-12>کارگردان : <a>Director Name</a></div><div class=col-12>ستارگان : <a>Actor One</a><a>Actor Two</a></div></div><div class='col-12 text-justify'>Own full synopsis.</div></div>"
            +"<div class=postMeta><h3><a href='/post/film/9/nine/'>Nine</a></h3><div class=text-justify>Different story.</div></div>"));
        JSONObject card=first(p,"cards");JSONArray meta=card.getJSONArray("metadata");
        check(meta.length()==6,"All actual feed metadata rows retained, not only genre");
        check(meta.toString().contains("Actor One، Actor Two")&&meta.toString().contains("Drama، Mystery"),"Inline names and genres stay separated");
        check(card.getString("summary").equals("Own full synopsis."),"Actual site text-justify synopsis is displayed for the same title");
        check(p.getJSONArray("cards").getJSONObject(1).getString("summary").equals("Different story."),"Adjacent feed summaries never borrowed");
        p=parse(wrap("<div class=postMeta><div class=col-9><h3><a href='/post/film/8/eight/'>Eight</a></h3><div>Own runtime</div><div class=related><a href='/post/film/9/nine/'>Nine</a><div class=genre>Wrong comedy</div></div></div></div>"));
        card=first(p,"cards");check(!card.getJSONArray("metadata").toString().contains("Wrong comedy"),"Nested related post metadata cannot be borrowed by parent title");
    }
    private static void completeTitles()throws Exception{
        JSONObject page=parse(wrap("<div id=filmList><div class='ty-compact-list watchList'><a href='/post/film/111/one/'><img alt='Poster' src='/one.jpg'></a><a href='/post/film/111/one/' title='The Complete Film (2026)'>The Complete…</a></div></div>"
            +"<article><h2><a href='/post/series/112/two/'>Law &amp; Order</a> (1990) سریال</h2><a href='/post/series/112/two/'><img alt='law order' src='/two.jpg'></a></article>"
            +"<article><a href='/post/film/113/three/'><img alt='poster' src='/three.jpg'></a></article>"),"https://rooz.example/user/watchlist/");
        JSONArray cards=page.getJSONArray("cards");
        check(cards.getJSONObject(0).getString("title").equals("The Complete Film (2026)"),"Bookmark title attribute retains complete title rather than ellipsis");
        check(cards.getJSONObject(1).getString("title").equals("Law & Order (1990) سریال"),"Heading includes text outside anchor and original capitalization");
        check(cards.getJSONObject(2).getBoolean("titleNeedsLookup"),"Image-only slug triggers canonical lookup");
        check(page.getJSONObject("detail").length()==0,"Catalog heading is not a detail title");
        JSONObject detail=parse(wrap("<div class=postMeta><h2><a href='/post/series/999/related/'>Related</a></h2></div><h2><a href='/post/series/112/two/'>Law &amp; Order (1990) سریال</a></h2>"),"https://rooz.example/post/series/112/two/").getJSONObject("detail");
        check(detail.getString("title").equals("Law & Order (1990) سریال")&&detail.getString("kind").equals("series"),"Detail heading matches current series, not another post");
    }
    private static void catalogMembership() throws Exception {
        JSONObject p=parse(wrap("<div class=postMeta><h3><a href='/post/film/1/one/'>One</a></h3>"
            +"<button class='watchlist btn-outline-warning' value=1 value2=watch>Watch</button>"
            +"<button class='watchlist btn-warning' value=1 value2=favorite>Favorite</button>"
            +"<button class='watchlist btn-warning' value=2 value2=watched>Other</button></div>"
            +"<div class=postMeta><h3><a href='/post/film/2/two/'>Two</a></h3></div>"
            +"<div class=postMeta><h3><a href='/post/film/3/three/'>Three</a></h3></div>"),"https://rooz.example/");
        JSONArray cards=p.getJSONArray("cards");
        check(cards.getJSONObject(0).getJSONArray("lists").toString().equals("[\"favorite\"]"),"Only the selected control for the same film is active");
        check(cards.getJSONObject(1).getJSONArray("lists").toString().equals("[\"watched\"]"),"Membership belongs to its exact post ID");
        check(cards.getJSONObject(2).getJSONArray("lists").length()==0,"No list membership is fabricated");
    }

    public static void main(String[] args) throws Exception {
        completeTitles();
        JSONObject actualDirectory=parse(wrap("<div class=unknown-menu><a href='/category/three-d/'>فیلم های سه بعدی</a></div>"
            +"<article><a href='/archive/channels/example/'><img data-src='/img/channel.png' alt='Example Channel'></a></article>"
            +"<article><a href='/archive/category/example/'><div data-bg='/img/category.webp'>Example Category</div></a></article>"
            +"<article class=artist><a href='/archive/advancedSearch/?director=55'><picture><source srcset='/img/director.webp 1x'><img alt='Example Director'></picture></a></article>"),
            "https://rooz.example/page/channels/");
        check(actualDirectory.getJSONArray("browseLinks").toString().contains("/category/three-d/"),"Unclassified navigation wrapper keeps official category URL");
        check(actualDirectory.getJSONArray("links").toString().contains("https://rooz.example/img/channel.png"),"Channel carries its own logo");
        check(actualDirectory.getJSONArray("links").toString().contains("https://rooz.example/img/category.webp"),"Category carries its own background artwork");
        JSONObject direct=first(actualDirectory,"cards");
        check(direct.getString("kind").equals("person")&&direct.getString("image").endsWith("/img/director.webp"),"A director search link is a portrait card with its own image");
        JSONObject officialMenu=parse("<nav><a href='/archive/series/new/'>سریال های جدید</a>"
            +"<a href='https://outside.example/archive/bad/'>سریال های برتر</a>"
            +"</nav><div class=content><div>Home</div></div>","https://rooz.example/");
        check(officialMenu.getJSONArray("browseLinks").length()==1,"Only a same-origin browse route survives menu stripping");
        check(first(officialMenu,"browseLinks").getString("url").endsWith("/archive/series/new/"),"Official catalog destination retained");
        catalogMembership();
        JSONObject completeEpisode=parse(wrap("<script>var STREAM={\"main\":{\"1\":{\"1\":{\"played\":true},\"2\":{\"played\":false}}}};</script><div class=cseason id=cseason_1><div><div class=dlbox-color>1080p</div><div class=eDbox><a href='https://media.example/e1.mkv'>قسمت ۰۱</a></div><div class=eSbox><div onclick=\"tmpURL='https://media.example/e1.mp4';\">قسمت ۰۱</div><div onclick=\"tmpURL='https://media.example/e2.mp4';\">قسمت ۰۲</div></div></div></div>"));
        check(completeEpisode.getJSONArray("sources").length()==3,"Episode download retained beside streams");
        check(completeEpisode.getJSONArray("sources").getJSONObject(0).getString("kind").equals("download"),"eDbox identifies direct episode download");
        check(completeEpisode.getJSONArray("sources").getJSONObject(0).getString("episode").equals("1"),"Download keeps its own episode");
        check(completeEpisode.getJSONArray("sources").getJSONObject(1).getBoolean("watched"),"Explicit played true is retained");
        check(!completeEpisode.getJSONArray("sources").getJSONObject(2).getBoolean("watched"),"Explicit played false is retained");
        JSONObject syncPage=parse(wrap("<script>var STREAM={\"main\":{\"1\":{\"1\":{\"played\":true,\"videos\":\"private-media\",\"subtitles\":[{\"id\":\"587881\",\"lang\":\"fa\"}]}}}};function streamSubtitles(){var SubParentName='42/Example';return '/json/subtitle/';}</script><div class=cseason id=cseason_1><div><div class=dlbox-color>WEBRip 1080p زبان اصلی</div><div class=eSbox><div onclick=\"tmpURL='https://media.example/e1.mp4';\">قسمت ۰۱</div></div><div onclick='streamSubtitles(\"main\",1,[1])'>زیرنویس هماهنگ</div><a onclick=\"listLcLNK('https://media.example/list/',true)\">لیست لینک ها</a></div></div>"));
        check(syncPage.getJSONArray("sources").length()==3,"Complete episode keeps stream, link list, and synchronized subtitle");
        String parsedSources=syncPage.getJSONArray("sources").toString();
        check(parsedSources.contains("Example%20S01E01%20Persian.srt"),"Subtitle uses exact static function filename convention");
        check(!parsedSources.contains("private-media"),"Private STREAM video object never reaches parser output");
        JSONObject commaDetail=parse(wrap("<div class=postMeta><h2>Own</h2><div class=metadata><div>ستارگان: <a>Garrett Hedlund</a><spl></spl><a>Carter Faith</a><spl></spl><a>John Doe</a></div><div>ژانر: <a>درام</a>، <a>معمایی</a> · <a>هیجان انگیز</a></div><div>کارگردان: <a>Shana Feste</a></div><div>کشور: <a>کره جنوبی</a><a>آمریکا</a></div></div></div>"));
        String commaMeta=commaDetail.getJSONObject("detail").getJSONArray("metadata").toString();
        check(commaMeta.contains("Garrett Hedlund، Carter Faith، John Doe"),"Separate actor links retain Persian comma boundaries");
        check(commaMeta.contains("درام، معمایی، هیجان انگیز")&&!commaMeta.contains("، ،"),"Existing genre delimiters never duplicate");
        check(commaMeta.contains("کارگردان: Shana Feste")&&!commaMeta.contains("Shana، Feste"),"Multiword individual names never split");
        check(commaMeta.contains("کره جنوبی، آمریکا"),"Country values stay whole with delimiters between entries");
        JSONObject spanGenres=parse(wrap("<div class=postMeta><h2>Own</h2><div class=metadata><div>ژانر: <span>جنایی</span><spl></spl><span>درام</span><spl></spl><span>علمی تخیلی</span></div></div></div>"));
        check(spanGenres.getJSONObject("detail").getJSONArray("metadata").toString().contains("جنایی، درام، علمی تخیلی"),"Genre separators survive span values and empty spl boundaries");
        JSONObject cardGenres=parse(wrap("<article><div class=postMeta><h3><a href='/post/film/1/own/'>Own</a></h3><div class=genre><a href='/archive/genre/crime/'>جنایی</a><spl></spl><a href='/archive/genre/thriller/'>هیجان انگیز</a></div></div></article>"));
        check(cardGenres.getJSONArray("cards").getJSONObject(0).getString("subtitle").equals("جنایی، هیجان انگیز"),"Carousel and card genre captions use the same separators as detail metadata");
        JSONObject episodeGrid=parse(wrap("<select id=cseason><option value=1>فصل اول</option><option value=26 selected>فصل بیست و ششم</option></select><div class=cseason id=cseason_26><div><div class=dlbox-color>WEBRip 1080p</div><div class=eSbox><div onclick=\"tmpURL='https://media.example/one.mp4';\"><span style='background-color:rgb(41, 128, 185);color:#fff'>قسمت ۰۱</span></div><div onclick=\"tmpURL='https://media.example/two.mp4';\"><span style='background-color:#d68910;color:#fff'>قسمت ۰۲</span></div></div></div></div>"));
        check(episodeGrid.getJSONArray("sources").getJSONObject(1).getString("episode").equals("2"),"Shared episode grid retains each clicked episode instead of first episode");
        check(episodeGrid.getJSONArray("sources").getJSONObject(0).getString("color").equals("rgb(41, 128, 185)"),"Stream keeps its own site colour");
        check(episodeGrid.getJSONArray("sources").getJSONObject(1).getString("color").equals("#d68910"),"Different site playback state keeps its distinct colour");
        check(episodeGrid.getJSONArray("seasons").getJSONObject(1).getBoolean("selected"),"Selected season from site is retained");
        JSONObject liveDetail=parse(wrap("<div class=film-panel><div><h2><a href='/post/film/41/own/'>Own (2026)</a></h2></div><div class=postMeta><a><img src='/img/381-571/own.webp'></a><div class=col-12><div>مدت: ۱۶۴ دقیقه</div><div>کارگردان: <a>Own Director</a></div><div>ستارگان: <a>Actor One</a><spl></spl><a>Actor Two</a></div></div><div class=text-justify>Own film story</div></div></div><div class=postMeta><h3><a href='/post/film/99/related/'>Related</a></h3><div class=meta>Wrong info</div></div>"),"https://rooz.example/post/film/41/own/");
        JSONObject ownDetail=liveDetail.getJSONObject("detail");
        check(ownDetail.optString("title").equals("Own (2026)"),"Live heading preceding postMeta identifies its own detail");
        check(ownDetail.getString("image").endsWith("/img/381-571/own.webp"),"Live detail keeps own high-resolution poster");
        check(ownDetail.getString("summary").equals("Own film story"),"Live text-justify story belongs to the detail");
        check(ownDetail.getJSONArray("metadata").length()==3&&!ownDetail.getJSONArray("metadata").toString().contains("Wrong info"),"Live metadata is complete and excludes recommendations");
        JSONObject votesPage=parse(wrap("<div class=postMeta><div class=likebox><span class=likeDislike data-id=41 data-action=plike>٪۷۳</span><span class=likeDislike data-id=41 data-action=pdislike>٪۲۷</span><span class=likeDislike data-id=99 data-action=plike>wrong</span></div><div><h3><a href='/post/film/41/own/'>Own</a></h3><div>۱۶۴ دقیقه</div><div>ستارگان: <a href='/archive/person/8/'>Actor One</a> <a href='/archive/person/9/'>Actor Two</a></div></div></div>"),"https://rooz.example/");
        JSONArray postVotes=first(votesPage,"cards").getJSONArray("votes");
        check(postVotes.length()==2,"Only own post votes are exposed");
        check(postVotes.getJSONObject(0).getString("label").equals("٪۷۳"),"Vote percentage retained exactly");
        check(postVotes.getJSONObject(1).getString("action").equals("pdislike"),"Negative vote uses observed action");
        JSONObject actualPager=parse(wrap("<ul class='row pagination'><li class='page-item active'><a href='/archive/category/new-films/'>1</a></li><li class=page-item><a href='/archive/category/new-films/2/'>2</a></li><li class=page-item><a href='/archive/category/new-films/2/'>»</a></li></ul>"),"https://rooz.example/");
        check(actualPager.getJSONArray("pagination").length()==3,"Actual site UL pagination retained on home");
        check(first(actualPager,"pagination").getBoolean("current"),"Active first archive page remains current on home");
        if (args.length>0) {
            if (args[0].equals("review-rich-feed")) richHomeFeed();
            else if (args[0].equals("review-password")) reviewPasswordIntent();
            else if(args[0].equals("review-submit")) reviewNamedSubmitters();
            else if(args[0].equals("review-watch")) reviewDetailWatchScope();
            else throw new AssertionError("Unknown fixture selection");
        } else {
            advancedSearch(); richHomeFeed(); sessionMarker(); releaseExtras(); queryPagination(); homeListAndPagination(); homeGroupsAndCarousel(); reportedCardAndBookmarkBugs(); catalog(); emptyAndLogin(); filmSources(); seriesSources(); forms(); commentsAndNavigation(); episodeOnlyAndAccountChange(); defensiveEdges();
            reviewPasswordIntent(); reviewNamedSubmitters(); reviewDetailWatchScope();
        }
        System.out.println("PASS parser fixtures (" + assertions + " assertions)");
    }
}
