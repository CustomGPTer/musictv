// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import kotlinx.serialization.Serializable
import java.util.Calendar
import kotlin.random.Random

/**
 * A music channel: press it and music videos play one after another, like the old music channels.
 * [songs] are "Artist | Title"; [artists] bring in more by those people. The listener's own channels are the same thing.
 */
@Serializable
data class Station(val id: String, val name: String, val blurb: String = "", val hue: Int = 330, val songs: List<String> = emptyList(), val artists: List<Artist> = emptyList(), val own: Boolean = false)

object Stations {
    private fun s(id: String, name: String, blurb: String, hue: Int, songs: String) = Station(id, name, blurb, hue, songs.trim().lines().map { it.trim() }.filter { it.contains('|') })

    val all: List<Station> by lazy { listOf(
        s("80s", "80s Hits", "Synths, big hair and bigger choruses", 318, """
            a-ha | Take On Me
            Duran Duran | Rio
            Eurythmics | Sweet Dreams (Are Made of This)
            Tears for Fears | Everybody Wants to Rule the World
            Wham! | Wake Me Up Before You Go-Go
            Culture Club | Karma Chameleon
            Dead or Alive | You Spin Me Round (Like a Record)
            Rick Astley | Never Gonna Give You Up
            Kate Bush | Running Up That Hill
            The Human League | Don't You Want Me
            Soft Cell | Tainted Love
            Cyndi Lauper | Girls Just Want to Have Fun
            Whitney Houston | I Wanna Dance with Somebody
            Michael Jackson | Billie Jean
            Prince | When Doves Cry
            Simple Minds | Don't You (Forget About Me)
            Spandau Ballet | Gold
            Bananarama | Venus
            Pet Shop Boys | West End Girls
            Madness | Our House
            Dexys Midnight Runners | Come On Eileen
            Frankie Goes to Hollywood | Relax
            Ultravox | Vienna
            Depeche Mode | Just Can't Get Enough
            Billy Ocean | When the Going Gets Tough
            Kim Wilde | Kids in America
            Bonnie Tyler | Total Eclipse of the Heart
            Toto | Africa
            Peter Gabriel | Sledgehammer
            Phil Collins | In the Air Tonight
            New Order | Blue Monday
            The Bangles | Walk Like an Egyptian
            Nena | 99 Luftballons
            Yazoo | Only You
            Erasure | A Little Respect
            Kenny Loggins | Danger Zone
        """),
        s("90s", "90s Hits", "Britpop, boy bands and Eurodance", 262, """
            Oasis | Wonderwall
            Blur | Song 2
            Pulp | Common People
            Spice Girls | Wannabe
            Take That | Back for Good
            Backstreet Boys | I Want It That Way
            The Verve | Bitter Sweet Symphony
            Natalie Imbruglia | Torn
            Robbie Williams | Angels
            Haddaway | What Is Love
            Corona | The Rhythm of the Night
            Snap! | Rhythm Is a Dancer
            The Cranberries | Zombie
            Alanis Morissette | Ironic
            No Doubt | Don't Speak
            TLC | Waterfalls
            Ace of Base | All That She Wants
            Robin S | Show Me Love
            Fatboy Slim | Praise You
            The Prodigy | Firestarter
            Jamiroquai | Virtual Insanity
            Sinead O'Connor | Nothing Compares 2 U
            Nirvana | Smells Like Teen Spirit
            R.E.M. | Losing My Religion
            Radiohead | Creep
            Savage Garden | Truly Madly Deeply
            Shania Twain | That Don't Impress Me Much
            Lou Bega | Mambo No. 5
            Eiffel 65 | Blue (Da Ba Dee)
            Chumbawamba | Tubthumping
            Supergrass | Alright
            Ash | Girl from Mars
            M People | Moving On Up
            Faithless | Insomnia
            Texas | Say What You Want
        """),
        s("00s", "2000s Throwback", "Indie discos and ringtones", 205, """
            The Killers | Mr. Brightside
            Arctic Monkeys | I Bet You Look Good on the Dancefloor
            Kylie Minogue | Can't Get You Out of My Head
            Outkast | Hey Ya!
            Beyoncé | Crazy in Love
            Britney Spears | Toxic
            Coldplay | Viva La Vida
            Amy Winehouse | Rehab
            Franz Ferdinand | Take Me Out
            Gorillaz | Feel Good Inc.
            Black Eyed Peas | I Gotta Feeling
            Nelly Furtado | Maneater
            Rihanna | Umbrella
            Justin Timberlake | Cry Me a River
            Sugababes | Push the Button
            Girls Aloud | Love Machine
            Snow Patrol | Chasing Cars
            Keane | Somewhere Only We Know
            Kaiser Chiefs | I Predict a Riot
            Scissor Sisters | I Don't Feel Like Dancin'
            Lady Gaga | Poker Face
            Shakira | Hips Don't Lie
            Gnarls Barkley | Crazy
            Eminem | Without Me
            Avril Lavigne | Sk8er Boi
            Busted | Year 3000
            McFly | All About You
            Daft Punk | One More Time
            Sophie Ellis-Bextor | Murder on the Dancefloor
            Kings of Leon | Sex on Fire
            Leona Lewis | Bleeding Love
            Natasha Bedingfield | Unwritten
            Evanescence | Bring Me to Life
            Linkin Park | Numb
            Duffy | Mercy
        """),
        s("6070s", "60s and 70s", "Motown, glam and disco", 38, """
            The Beatles | Hey Jude
            ABBA | Dancing Queen
            The Rolling Stones | Paint It, Black
            Queen | Bohemian Rhapsody
            David Bowie | Life on Mars?
            Fleetwood Mac | Go Your Own Way
            The Jackson 5 | I Want You Back
            Bee Gees | Stayin' Alive
            Elton John | Tiny Dancer
            The Kinks | You Really Got Me
            T. Rex | Get It On
            Slade | Cum On Feel the Noize
            Electric Light Orchestra | Mr. Blue Sky
            Gloria Gaynor | I Will Survive
            Boney M. | Rasputin
            Marvin Gaye | I Heard It Through the Grapevine
            The Supremes | You Can't Hurry Love
            Stevie Wonder | Superstition
            Blondie | Heart of Glass
            The Beach Boys | Good Vibrations
            Simon & Garfunkel | Mrs. Robinson
            Rod Stewart | Maggie May
            Earth, Wind & Fire | September
            Chic | Le Freak
            Donna Summer | I Feel Love
            The Who | My Generation
            Dusty Springfield | Son of a Preacher Man
            Creedence Clearwater Revival | Fortunate Son
            Sister Sledge | We Are Family
            Thin Lizzy | The Boys Are Back in Town
            10cc | I'm Not in Love
            Wizzard | See My Baby Jive
            The Animals | The House of the Rising Sun
            Eagles | Hotel California
        """),
        s("rock", "Rock", "Turn it up", 6, """
            AC/DC | Thunderstruck
            Guns N' Roses | Sweet Child O' Mine
            Foo Fighters | Everlong
            Bon Jovi | Livin' on a Prayer
            Led Zeppelin | Immigrant Song
            Metallica | Enter Sandman
            Red Hot Chili Peppers | Californication
            Aerosmith | Walk This Way
            Def Leppard | Pour Some Sugar on Me
            Journey | Don't Stop Believin'
            Muse | Supermassive Black Hole
            Royal Blood | Figure It Out
            Queens of the Stone Age | No One Knows
            The White Stripes | Seven Nation Army
            Green Day | Basket Case
            Rage Against the Machine | Killing in the Name
            Pearl Jam | Even Flow
            Van Halen | Jump
            Europe | The Final Countdown
            Whitesnake | Here I Go Again
            Iron Maiden | Run to the Hills
            Black Sabbath | Paranoid
            Deep Purple | Smoke on the Water
            Lynyrd Skynyrd | Free Bird
            Survivor | Eye of the Tiger
            ZZ Top | Gimme All Your Lovin'
            Stereophonics | Dakota
            U2 | Where the Streets Have No Name
            Soundgarden | Black Hole Sun
            Audioslave | Like a Stone
            Billy Idol | Rebel Yell
            Joan Jett & the Blackhearts | I Love Rock 'n Roll
        """),
        s("dance", "Dance", "Floor fillers, all night", 285, """
            Calvin Harris | Feel So Close
            Avicii | Levels
            David Guetta | Titanium
            Swedish House Mafia | Don't You Worry Child
            Fisher | Losing It
            Joel Corry | Head & Heart
            Disclosure | Latch
            Duke Dumont | Ocean Drive
            Eric Prydz | Call on Me
            Basement Jaxx | Where's Your Head At
            Stardust | Music Sounds Better with You
            Modjo | Lady (Hear Me Tonight)
            Armand Van Helden | You Don't Know Me
            Spiller | Groovejet (If This Ain't Love)
            Benny Benassi | Satisfaction
            Darude | Sandstorm
            ATB | 9 PM (Till I Come)
            Meduza | Piece of Your Heart
            Sigala | Easy Love
            Clean Bandit | Rather Be
            Rudimental | Feel the Love
            Sub Focus | Turn Back Time
            Chase & Status | Blind Faith
            Pendulum | Watercolour
            Purple Disco Machine | Hypnotized
            Robin Schulz | Prayer in C
            Kungs | This Girl
            Gorgon City | Ready for Your Love
            Alesso | Heroes (we could be)
            Zedd | Clarity
            Martin Garrix | Animals
            MK | 17
        """),
        s("pop", "Pop Now", "What everyone is playing this week", 340, ""),
        s("chill", "Chill", "Slow evenings", 188, """
            Norah Jones | Don't Know Why
            Jack Johnson | Better Together
            Zero 7 | In the Waiting Line
            Massive Attack | Teardrop
            Air | La Femme d'Argent
            Khruangbin | Time (You and I)
            Bon Iver | Holocene
            Hozier | Cherry Wine
            Sade | Smooth Operator
            London Grammar | Strong
            The xx | Intro
            Cigarettes After Sex | Apocalypse
            Moby | Porcelain
            Lana Del Rey | Video Games
            Ben Howard | Only Love
            José González | Heartbeats
            Fleetwood Mac | Dreams
            Morcheeba | The Sea
            Portishead | Glory Box
            Billie Eilish | ocean eyes
            Tom Misch | It Runs Through Me
            Jorja Smith | Blue Lights
            Nick Drake | Pink Moon
            Rhye | Open
            Bonobo | Cirrus
            Angus & Julia Stone | Big Jet Plane
            Olivia Dean | Dive
            Leon Bridges | Coming Home
        """),
        s("hiphop", "Hip-Hop", "Classics and new school", 20, """
            Dr. Dre | Still D.R.E.
            2Pac | California Love
            The Notorious B.I.G. | Juicy
            Eminem | Lose Yourself
            Jay-Z | Empire State of Mind
            Kanye West | Stronger
            Kendrick Lamar | HUMBLE.
            Stormzy | Shut Up
            Dizzee Rascal | Bonkers
            Skepta | Shutdown
            Dave | Location
            50 Cent | In Da Club
            Snoop Dogg | Drop It Like It's Hot
            OutKast | Ms. Jackson
            Missy Elliott | Work It
            Nas | N.Y. State of Mind
            Run-DMC | It's Tricky
            Coolio | Gangsta's Paradise
            House of Pain | Jump Around
            Cypress Hill | Insane in the Brain
            A Tribe Called Quest | Can I Kick It?
            Lauryn Hill | Doo Wop (That Thing)
            Drake | Hotline Bling
            Travis Scott | SICKO MODE
            Little Simz | Venom
            Tyler, The Creator | EARFQUAKE
            Tinie Tempah | Pass Out
            Nelly | Hot in Herre
            Wu-Tang Clan | C.R.E.A.M.
            Fugees | Ready or Not
        """),
        s("soul", "R&B and Soul", "Smooth and heartfelt", 300, """
            Aretha Franklin | Respect
            Otis Redding | (Sittin' On) The Dock of the Bay
            Bill Withers | Lovely Day
            Al Green | Let's Stay Together
            Luther Vandross | Never Too Much
            Alicia Keys | Fallin'
            Usher | Yeah!
            Destiny's Child | Say My Name
            Boyz II Men | End of the Road
            Erykah Badu | On & On
            D'Angelo | Brown Sugar
            Maxwell | Ascension (Don't Ever Wonder)
            Craig David | 7 Days
            Mary J. Blige | Family Affair
            Ne-Yo | So Sick
            Frank Ocean | Thinkin Bout You
            SZA | Good Days
            Daniel Caesar | Best Part
            Michael Kiwanuka | Cold Little Heart
            Emeli Sandé | Next to Me
            John Legend | Ordinary People
            Jill Scott | Golden
            Brandy & Monica | The Boy Is Mine
            Teddy Pendergrass | Turn Off the Lights
            Sam Cooke | A Change Is Gonna Come
            Etta James | At Last
            Jackie Wilson | (Your Love Keeps Lifting Me) Higher and Higher
            Silk Sonic | Leave the Door Open
            Cleo Sol | Know That You Are Loved
        """),
        s("indie", "Indie", "Guitars from small venues", 152, """
            The Smiths | This Charming Man
            The Stone Roses | I Wanna Be Adored
            The Strokes | Last Nite
            The Libertines | Can't Stand Me Now
            Bloc Party | Banquet
            Foals | My Number
            Two Door Cinema Club | What You Know
            The Wombats | Let's Dance to Joy Division
            Vampire Weekend | A-Punk
            MGMT | Kids
            Phoenix | 1901
            Arcade Fire | Wake Up
            Florence + the Machine | Dog Days Are Over
            The Vaccines | If You Wanna
            Tame Impala | The Less I Know the Better
            The 1975 | Chocolate
            Wolf Alice | Don't Delete the Kisses
            Fontaines D.C. | Starburster
            IDLES | Never Fight a Man with a Perm
            Sam Fender | Seventeen Going Under
            Elbow | One Day Like This
            Doves | There Goes the Fear
            The Courteeners | Not Nineteen Forever
            Editors | Munich
            Interpol | Obstacle 1
            Yeah Yeah Yeahs | Maps
            The Maccabees | Pelican
            Alt-J | Breezeblocks
            Blossoms | Charlemagne
            Wet Leg | Chaise Longue
        """),
        s("country", "Country", "Boots, trucks and heartbreak", 28, """
            Johnny Cash | Hurt
            Dolly Parton | Jolene
            Kenny Rogers | The Gambler
            John Denver | Take Me Home, Country Roads
            Willie Nelson | On the Road Again
            Garth Brooks | Friends in Low Places
            Shania Twain | Man! I Feel Like a Woman!
            Chris Stapleton | Tennessee Whiskey
            Luke Combs | Beautiful Crazy
            Zach Bryan | Something in the Orange
            Kacey Musgraves | Rainbow
            Carrie Underwood | Before He Cheats
            Tim McGraw | Live Like You Were Dying
            Brooks & Dunn | Boot Scootin' Boogie
            Alan Jackson | Chattahoochee
            George Strait | Amarillo by Morning
            Patsy Cline | Crazy
            Miranda Lambert | The House That Built Me
            Eric Church | Springsteen
            Lainey Wilson | Heart Like a Truck
            Tyler Childers | Feathered Indians
            Glen Campbell | Rhinestone Cowboy
            Tammy Wynette | Stand by Your Man
            Lady A | Need You Now
            Zac Brown Band | Chicken Fried
            Billy Ray Cyrus | Achy Breaky Heart
            Dixie Chicks | Wide Open Spaces
            Jelly Roll | Save Me
        """),
    ) }

    private val christmas by lazy { s("xmas", "Christmas", "Every one you know the words to", 128, """
            Wham! | Last Christmas
            Mariah Carey | All I Want for Christmas Is You
            Slade | Merry Xmas Everybody
            Wizzard | I Wish It Could Be Christmas Everyday
            The Pogues | Fairytale of New York
            Shakin' Stevens | Merry Christmas Everyone
            Band Aid | Do They Know It's Christmas?
            Chris Rea | Driving Home for Christmas
            Paul McCartney | Wonderful Christmastime
            Elton John | Step into Christmas
            Brenda Lee | Rockin' Around the Christmas Tree
            Bobby Helms | Jingle Bell Rock
            Bing Crosby | White Christmas
            Nat King Cole | The Christmas Song
            Dean Martin | Let It Snow! Let It Snow! Let It Snow!
            Andy Williams | It's the Most Wonderful Time of the Year
            Michael Bublé | It's Beginning to Look a Lot Like Christmas
            Leona Lewis | One More Sleep
            Jona Lewie | Stop the Cavalry
            Mud | Lonely This Christmas
            East 17 | Stay Another Day
            The Waitresses | Christmas Wrapping
            José Feliciano | Feliz Navidad
            Kelly Clarkson | Underneath the Tree
            Ariana Grande | Santa Tell Me
            The Darkness | Christmas Time (Don't Let the Bells End)
            John Lennon | Happy Xmas (War Is Over)
            Aled Jones | Walking in the Air
        """) }

    /** The ready-made channels for this time of year (Christmas joins in from late November). */
    fun ready(now: Calendar = Calendar.getInstance()): List<Station> {
        val m = now.get(Calendar.MONTH); val d = now.get(Calendar.DAY_OF_MONTH)
        return if ((m == Calendar.DECEMBER && d <= 28) || (m == Calendar.NOVEMBER && d >= 24)) listOf(christmas) + all else all
    }

    fun byId(id: String): Station? = (all + christmas).firstOrNull { it.id == id }

    /** Which songs to go for next: not one of the last ones played, and never the same artist twice running. */
    fun choose(st: Station, recent: Collection<String>, n: Int, rnd: Random = Random): List<String> {
        if (st.songs.isEmpty()) return emptyList()
        val fresh = st.songs.filter { it !in recent }.ifEmpty { st.songs }.shuffled(rnd)
        val out = ArrayList<String>(); val later = ArrayList<String>()
        for (x in fresh) { if (out.lastOrNull()?.substringBefore('|') == x.substringBefore('|')) later += x else out += x; if (out.size == n) break }
        return (out + later).take(n)
    }
}

/** Finds the actual videos for a channel, a few at a time, so it starts quickly and never runs dry. */
class Tuner(private val finder: Finder) {
    private val recent = HashMap<String, ArrayDeque<String>>()
    private fun remember(st: String, k: String, max: Int) { val q = recent.getOrPut(st) { ArrayDeque() }; q.addLast(k); while (q.size > max) q.removeFirst() }

    /** Up to [n] music videos for [st], leaving out anything in [skip] (video ids already queued). Call off the main thread. */
    fun more(st: Station, n: Int, skip: Set<String>, rnd: Random = Random): List<Track> {
        val out = ArrayList<Track>()
        if (st.id == "pop") {
            val pool = runCatching { finder.trending() }.getOrDefault(emptyList())
            val seen = synchronized(recent) { recent[st.id].orEmpty().toSet() }
            val fresh = pool.filter { it.id !in skip && it.id !in seen }.ifEmpty { pool.filter { it.id !in skip } }
            // Most popular first, loosely shuffled.
            out += fresh.withIndex().sortedBy { it.index + rnd.nextInt(12) }.map { it.value.copy(video = true) }.take(n)
            synchronized(recent) { out.forEach { remember(st.id, it.id, (pool.size * 0.6).toInt().coerceAtLeast(4)) } }
            return out
        }
        var tries = 0
        while (out.size < n && tries++ < 4) {
            val fromArtists = st.artists.isNotEmpty() && (st.songs.isEmpty() || rnd.nextInt(3) > 0)
            if (fromArtists) {
                val a = st.artists[rnd.nextInt(st.artists.size)]
                val vids = runCatching { finder.artist(a.id, a.name).videos.ifEmpty { finder.songs("${a.name} official video", Find.VIDEOS).filter { Names.sameArtist(it.artist, a.name) } } }.getOrDefault(emptyList())
                val seen = synchronized(recent) { recent[st.id].orEmpty().toSet() }
                val pick = vids.filter { t -> t.id !in skip && out.none { it.id == t.id } && t.id !in seen && (t.durationSec == 0L || t.durationSec in 60..900) }.ifEmpty { vids.filter { t -> t.id !in skip && out.none { it.id == t.id } } }.take(15).shuffled(rnd).take(2)
                pick.forEach { out += it.copy(video = true); synchronized(recent) { remember(st.id, it.id, 40) } }
            } else {
                val seen = synchronized(recent) { recent[st.id].orEmpty().toList() }
                for (line in Stations.choose(st, seen, n - out.size, rnd)) {
                    synchronized(recent) { remember(st.id, line, (st.songs.size * 0.7).toInt().coerceAtLeast(1)) }
                    val v = runCatching { finder.videoFor(line.substringBefore('|').trim(), line.substringAfter('|').trim()) }.getOrNull() ?: continue
                    if (v.id !in skip && out.none { it.id == v.id }) out += v
                }
            }
        }
        return out.take(n)
    }
}
