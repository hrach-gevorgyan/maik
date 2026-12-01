# When something goes wrong

> maik runs a small model on your phone, for when you're offline. It knows far less
> than an online assistant, can be confidently wrong, and nothing it says is
> guaranteed. See [what maik is](../README.md#why-maik).

## "App not installed" when updating

Releases are debug-signed for now, so each one has a different key and Android won't
treat the new one as an update. **Back up your chats** (Settings → Chats → Save to
file), uninstall the old version, install the new one, then restore.

This goes away once a signing key is set up — see [RELEASING.md](RELEASING.md#signing).

## The answers are poor

- **Use Smart** if your phone has the memory. It answers noticeably better than Fast.
- **Ask one thing at a time.** A small model loses track of compound questions.
- **Give it the context.** It can't look anything up.
- **Switch to Long** (the Short | Long switch above the message box) when you want
  reasoning, not a summary.
- **Tap Retry** under the answer. Each try is different.
- **Edit your instructions** in Settings → Answers → Instructions for a different
  voice or standing rules. An update never replaces what you wrote.
- **Start a new chat** for a new subject. A chat remembers about 30 short exchanges;
  past that, the oldest are dropped and the chat says so.

For anything exact — a price, a timetable, a command, a quote — assume it's wrong
until you've checked it.

## It crashed, or closed while starting

Usually the graphics chip. Some phones crash when a model loads on it, where nothing
can catch the error. maik notices at the next launch and switches back to the
processor by itself, so reopening normally fixes it. The processor is the default
anyway.

If it keeps happening, the phone is probably short of free memory. Close other apps,
or switch to **Fast** in Settings → Model.

## It gets hot, or stops mid-answer

Writing an answer is real work for the phone. **Save battery** (Settings → Phone, on by
default) uses fewer processor cores, won't start an answer while the phone is already
overheating, and stops an answer if it gets too hot. Turning it off makes answers a
little faster and the phone warmer.

A phone in a case, in the sun or on a charger heats up much sooner.

## It's slow

- **The first start after a download is the slow one** — the model is prepared once.
  After that, starting takes a few seconds.
- **Smart is slower than Fast** by design. Use Fast for quick everyday questions.
- **Short answers** come back sooner than Long ones.
- You can type and send while the model is still starting; your question waits and is
  answered as soon as it's ready.

## The download won't finish

- **It resumes.** Reopen maik and tap Continue; nothing already downloaded is lost.
- **It's checked.** A damaged file is refused, not installed, and you're offered a
  fresh download.
- **It needs room:** about 3.3 GB free for Fast, 4.6 GB for Smart.
- **Mobile data:** maik asks before using it.

## maik asks to download a model again

Android can delete app files when the phone runs out of space. maik checks the model
at launch and asks rather than crashing. Free some space and download again.

## My chats disappeared

If maik ever can't read its saved chats, it keeps a copy aside and refuses to save
over them until you restart, so nothing is overwritten. Restart maik first.

Back up regularly in Settings → Chats. Chats are deliberately **not** in Google's
cloud backup — they never leave the phone.

## Voice or Read aloud does nothing

Both use your phone's own services. Voice typing needs a speech recogniser with its
offline language installed; Read aloud needs a text-to-speech voice. Both can be
added in Android's settings — maik doesn't bring its own.

## The camera button is missing

It appears once a model is loaded or loading. Both Smart and Fast can read photos.
