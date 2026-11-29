# Subshell glossary

Words that come back across the whole app. Pick one translation for each before
translating the file, and use it everywhere: a reader sees the same thing called
the same way on every screen. `tools/translation-consistency.py` checks a
translation against this table (see "What we check" in `TRANSLATING.md`).

How to fill it in: write your choice in your language's column. Give the forms
the checker should accept, separated by commas, as the start of a word
anywhere in a word (`publicaci` accepts publicación and publicaciones, and a compound counts). Leave a cell empty if a term
needs no fixed choice. The Norwegian column is a worked example; the cells hold only the forms, notes go in the meaning column.

"Count" is how many English strings use the term (2026-11-17), so the first rows
matter most.

| English | Count | Meaning in Subshell | nb | es-419 |
|---|---|---|---|---|
| post, posts | 387 | A Reddit submission (noun). Also the verb "Post" on a button. | innlegg, publiser, legg ut, legge ut | publicaci, publicar |
| community, communities | 271 | A subreddit (r/name). Reddit's own word; "subreddit" is rare in the app. | fellesskap | comunidad |
| comment, comments | 230 | A comment under a post. | komment | coment |
| account | 193 | A signed-in Reddit account on this phone. | konto | cuenta |
| moderator | 105 | A community's moderator ("mod" in compounds below). | moderator | moderador, moderaci |
| hidden, hide | 88 | Hidden from the reader's lists (local or on Reddit). | skjul, skjult | ocult |
| video | 87 |  | video | video |
| saved | 81 | A post or comment the reader saved on Reddit (Saved list). | lagre, lagret | guard |
| reply, replies | 72 | An answer to a comment or message. | svar | respuesta, respond |
| feed | 69 | A list of posts (Home, Popular, a community). | feed | feed |
| mute, muted, unmute | 68 | Silencing a community or chat for a while. Not the same as hide or block. | demp | silenci |
| permission | 67 | Android or Reddit permission (what the app or account may do). | tillatelse | permiso |
| media | 67 | Images, GIFs and videos together. | medie | multimedia |
| authorize, authorization | 63 | Giving an app access to the Reddit account. nb: never "autorisasjon". | gi tilgang, tilgang | autoriz, autoríz, acceso |
| link | 59 | A web address. | lenke | enlace |
| backup | 55 | Subshell's settings backup file. | sikkerhetskopi | copia de seguridad, copias de seguridad |
| remove | 53 | A moderator removing a post or comment; also removing an item from a list. | fjern | quit, quít, elimin |
| message | 52 | A private message or chat message. | melding | mensaje |
| flair | 49 | Reddit's label on a post or user. Many languages keep "flair". nb: never inflected ("denne flair"). | flair | flair |
| sign in, sign-in | 49 | Logging in to Reddit. | logg, innlogging | sesión |
| Reddit returned | 49 | Start of many error messages: what Reddit's server answered. | Reddit sendte | Reddit respondió |
| image | 47 |  | bilde | imagen, imágenes |
| chat, conversation | 44 | Reddit chat (direct messages). | chat, samtale | chat, conversaci |
| You | 42 | The tab with the reader's own profile and lists. | Du | Tú |
| users, people | 40 | People found by search, or users in a community. nb: never "personer". | bruker | usuario |
| report | 39 | Reporting a post or comment to moderators. | rapport | denuncia, denunci |
| NSFW | 39 | Not safe for work. Keep "NSFW". | NSFW | NSFW |
| profile | 39 | A Reddit user's profile page. | profil | perfil |
| Modmail | 38 | Reddit's moderator mail. Keep "Modmail". | Modmail | Modmail |
| update | 34 | A new version of the app. | oppdater | actualiz |
| blocked, block | 30 | Blocking a Reddit user. | blokker | bloque |
| Inbox | 29 | The tab with messages, replies and notifications. | Innboks | Bandeja |
| draft | 29 | Unsent text kept for later. | utkast | borrador |
| New | 27 | The sort order "New" (newest first) and "new" posts. | ny, nye | nuev |
| Wiki | 26 | A community's wiki pages. | wiki | wiki |
| Client ID | 26 | The Reddit app id the reader sets up once. Keep "Client ID". | Client ID | Client ID |
| All | 25 | The feed r/all, and "all" in general. | alle | Todo, todas, todos |
| crosspost | 22 | Sharing a post into another community. | krysspost | crosspost |
| vote, upvote, downvote | 20 | Reddit's voting. | stem | vot |
| Settings | 18 | The app's settings screen. | innstilling | Configuración |
| custom feed | 18 | A feed the reader builds from several communities. | egen feed | feed personalizado |
| Home | 18 | The Home feed (the reader's communities). | Hjem | Inicio |
| note | 17 | A private note or a moderator's internal note. | notat | nota |
| lock | 17 | Locking a thread (no new comments) or locking the app. | lås | bloque |
| restore | 16 | Restoring a backup. | gjenopprett | restaur |
| thread | 15 | A post with its comments. | tråd | hilo |
| gallery | 13 | A post with several images. | galleri | galería |
| spoiler | 13 | Content covered until tapped. | spoiler | spoiler |
| swipe | 13 | Swiping a post or comment sideways. | sveip | desliz |
| offline | 12 | Saved for reading without a connection. | frakoblet | sin conexión |
| follow | 12 | Following a post or user for updates. | følg | segu, sigu |
| Popular | 11 | The Popular feed. | Populær | Popular |
| ban | 10 | A moderator banning a user from a community. | utesteng | expuls |
| Direct Chat | 10 | Reddit's chat as a feature name. | Direkte Chat | Chat directo |
| Joined | 9 | The tab and list of communities the reader is a member of. | Medlem | Unid |
| leave | 9 | Leaving (unsubscribing from) a community. | forlat | abandon |
| mod queue | 9 | Moderators' list of items to review. | modkø | cola de moderación |
| sort | 9 | Sort order of posts or comments. | sorter | orden |
| Unread | 9 | Not yet read. | ules | no leíd, No leíd |
| approve | 8 | A moderator approving an item. | godkjenn | aprob, aprueb, apruéb |
| distinguish | 8 | A moderator marking their comment as a moderator's. | merk som moderator, moderatormerke | destac |
| notification | 7 | An Android notification. | varsel | notificaci |
| removal reason | 7 | A community's reason for removing an item. | fjerningsårsak | motivo de eliminación |
| pinned | 6 | Pinned to the top of a feed. | festet | fijad |
| mod log | 6 | The list of moderator actions. | modlogg | registro de moderación |
| browser | 6 | The web browser. | nettleser | navegador |
| online | 6 | Reddit's online status (whether others see you online). | nettstatus, pålogget | en línea |
| scroll | 5 | Scrolling a list. | scroll | desplaz, desplac |
| User management | 5 | The moderator tool for managing users. | Brukeradministrasjon | Gestión de usuarios |
| Your reading | 4 | The reading-history feature (a name). | Lesingen din | Tu lectura |

Names of screens, tabs and settings also appear inside sentences ("Turn on
Open supported links", "Show r/x in Joined"). Translate the name the same way
inside the sentence as on its own: the checker lists sentences where it differs.
