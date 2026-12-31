# JobPilot

An Android app that takes the running around out of applying for jobs. It collects the jobs from your job alert emails, shows which ones ask for your skills, and takes you to the ones you pick, one after the other. **You apply; JobPilot opens the next job and keeps track.**

It works for any profession: you add your own skills and job titles.

## Get the app

**[Download the latest APK](https://github.com/Arjun7945/jobpilot/releases/latest)** (Android 12 or newer)

1. Open the link on your phone and download the file that ends in `.apk`.
2. Open it. Android asks whether your browser may install apps: allow it, go back, and tap **Install**.
3. Open JobPilot. It guides you through the setup, which takes about 10 minutes.

On newer Android versions, a switch can be blocked with the words "Restricted setting". Then open Settings > Apps > JobPilot, tap the three dots, and choose **Allow restricted settings**.

To update, install the newer APK over the old one. Your data stays.

**You need** a Gmail account that receives job alerts, with 2-Step Verification switched on. JobPilot uses a Google *app password*, and the setup shows where to make one.

## What it does

- **Hunt**: reads the alert emails of the portals you tick, in your Inbox, All Mail or a label of your own, and shows each job as it comes in.
- **Find my job alerts**: looks at senders and subjects to tell you which portals already write to you.
- **Jobs**: every job, marked by colour and in words. Orange asks for your skills, grey doesn't say, red is not for you.
- **Pilot**: tick the jobs you want. JobPilot opens the first one in its own app or website. A small floating pilot, which you can drag anywhere, shows "Job 2 of 5" with **Done, next** and **Skip**.
- **My resume and cover letter**: add your files once, up to five of each. When a site asks for one, tap **My resume** or **My cover letter** on the floating pilot, then upload on the site, and pick it in Android's file picker. If you don't see it there, tap the three lines and choose JobPilot. An app with its own upload screen may not offer that picker.
- **Several emails**: add more than one Gmail, each with its own app password. You hunt in one at a time and switch with a tap. Each has its own job list; skills, portals and other settings are the same for all.
- **Profile**: your name and address from Gmail, your files and your skills on one page.
- **Activity**: where you applied, what you skipped, and the week at a glance.
- **Today's jobs**: under Settings > Gmail and job sites, choose how new jobs should be, from **Today** to 2 weeks. Indeed and Glassdoor say how old a job is; for other portals the day of the alert email counts.
- **Filter**: by date, today included, and by states and cities of India.

| Portal | How JobPilot reads it |
|---|---|
| Naukri, Indeed, Glassdoor, LinkedIn, foundit, Cutshort, Instahyre | Their job alert emails |
| Career pages of companies such as Capgemini and Wipro | Alert emails sent through jobs2web.com |

No alerts, no jobs: switch on job alerts at each portal first. JobPilot finds jobs only in these emails. It never reads or searches inside the job apps.

## What it never does

- It never fills in or sends an application.
- It never automates LinkedIn or Naukri. It opens their links and nothing more.

## Your privacy

- There is no JobPilot server, no account, no ads and no tracking. Jobs, skills, resumes, cover letters and settings stay on your phone.
- Gmail is opened read-only, straight from your phone. App passwords are stored encrypted. You can remove them in Settings, and withdraw them in your Google account at any time.
- Your name comes from the sender line of your latest sent emails. JobPilot doesn't read their text or who they went to.
- Resumes and cover letters are in JobPilot's private folder. Other apps and sites get only the file you pick.
- The floating pilot reads nothing from the app below it.

| Permission | What for |
|---|---|
| Display over other apps | The floating pilot. Without it you use the buttons in the notification |
| Notifications | The job you are at, with Done and Skip |

JobPilot has no accessibility service, so it can't read your screen.

## Good to know

- JobPilot has been tested on one phone with Android 12. Other phones should work, but haven't been tried.
- A portal can change its emails at any time. If a hunt suddenly finds nothing, please open an issue. Remove personal links from any email you paste, because some of them sign you in.
- JobPilot is not connected to any of the portals named here. Their names belong to their owners.

## Build it yourself

You need JDK 17 or newer and the Android SDK (platform 35).

```sh
./gradlew testDebugUnitTest   # the tests
./gradlew assembleDebug       # installs next to the released app, with its own data
./gradlew assembleRelease     # optimised
```

Without a signing key, release builds are signed with your own debug key. To use a key of yours, point the Gradle property `jobpilot.signing` to a properties file with `storeFile`, `keyAlias` and `password`. Never commit it.

Written in Kotlin with Jetpack Compose. The code is in `app/src/main/java/com/jobpilot`: `AlertParser.kt` reads the emails, `JobMatcher.kt` compares them with your skills, and `Rounds.kt` takes you through the jobs.

### Add a portal

1. Add it to `Source` in `Jobs.kt`, with the address its alerts come from and the hosts its links may point to.
2. Write its reader in `AlertParser.kt`.
3. Add a test to `AlertParserTest.kt` with a made-up email in the same layout. Never use a real one: alert links often contain a login.

## Licence

[Apache License 2.0](LICENSE). The fonts Geist and Geist Mono come under the SIL Open Font License; see `app/src/main/assets/font-licenses`.
