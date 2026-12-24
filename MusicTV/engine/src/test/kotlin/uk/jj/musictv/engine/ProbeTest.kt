// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine
import org.junit.Test
import org.junit.Assume.assumeTrue
/** Asks the real music site for one of everything. Off unless run with -Dlive=true. */
class ProbeTest {
  @Test fun probe() {
    assumeTrue(System.getProperty("live") == "true")
    val http = HttpDownloader.defaultClient(); val np = NewPipeEngine(HttpDownloader(http)); val f = Finder(Catalogue(http), np); val tuner = Tuner(f)
    fun <T> t(n:String,b:()->T){ try { val s=System.currentTimeMillis(); println("== $n"); b(); println("   (${System.currentTimeMillis()-s} ms)") } catch(e:Throwable){ println("   FAIL $e") } }
    fun p(x:Track)=println("   ${x.title} | ${x.artist} | ${x.album} | ${x.durationSec} | v=${x.video} | ${x.id}")
    for (k in Find.entries) t("find $k") { val r=f.search("queen bohemian rhapsody".takeIf{k!=Find.ARTISTS&&k!=Find.ALBUMS}?: "queen",k); println("   n=${r.items.size} next=${r.next!=null}"); r.items.take(3).forEach{ if(it is Hit.Song) p(it.t) else println("   $it") } }
    t("radio"){ f.radio(Track("fJ9rUzIMcZQ","Bohemian Rhapsody","Queen")).also{println("   n=${it.size}")}.take(6).forEach(::p) }
    t("artist"){ val a=f.artist("UCEPMVbUzImPl4p8k4LkGevA","Queen"); println("   songs=${a.songs.size} singles=${a.singles.take(2)} albums=${a.albums.size} videos=${a.videos.size} lists=${a.lists.size} similar=${a.similar.size}"); a.songs.take(2).forEach(::p); a.videos.take(2).forEach(::p); a.albums.firstOrNull()?.let{ val l=f.album(it); println("   album ${l.title} ${l.by} ${l.tracks.size}"); l.tracks.take(2).forEach(::p) } }
    t("trending"){ f.trending().take(4).forEach(::p) }
    t("charts"){ f.charts().take(5).forEach{ println("   "+it.title) } }
    for (id in listOf("80s","rock","xmas","pop","chill")) t("station $id"){ tuner.more(Stations.byId(id)!!,5,emptySet()).forEach(::p) }
    t("replacement"){ f.replacement(Track("zzzzzzzzzzz","Take On Me","a-ha",durationSec=225))?.let(::p) }
    t("karaoke"){ f.karaoke(Track("zzzzzzzzzzz","Wonderwall","Oasis",durationSec=258))?.let(::p) }
    t("lyrics"){ val l=LyricsSource.fetch(http, Track("x","Wonderwall","Oasis",durationSec=258)); println("   synced=${l?.synced?.size} plain=${l?.plain?.length}") }
  }
}
