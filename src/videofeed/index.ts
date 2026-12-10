import feedDex from '../assets/feed.dex'

export const manifest = {
  id: 'app.entinyflow.videofeed',
  name: 'Video Feed',
  version: '0.1.0',
  description: {
    en: 'A TikTok-style vertical video feed built from the videos in your groups and channels',
    uk: 'Стрічка відео у стилі TikTok з відео ваших груп і каналів',
  },
  grants: ['account.read', 'unsafe.jvm'],
} satisfies inu.Manifest

let dexLoaded = false

function ensureDex(): void {
  if (dexLoaded) return
  inu.jvm.loadDex(feedDex)
  dexLoaded = true
}

inu.registerGlobalAction({
  id: 'videofeed.open',
  text: (ctx) => (ctx.account.isCurrent() ? 'Video feed' : `Video feed (${ctx.account.userId})`),
  icon: inu.icons.svg(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z"/></svg>',
  ),
  callback: (ctx) => {
    try {
      ensureDex()
      const plugin = inu.jvm.cls('app.entinyflow.videofeed.FeedPlugin')
      plugin.callStatic('init', ctx.account.id)
      plugin.callStatic('open', ctx.account.id)
    } catch (e) {
      console.error('videofeed: failed to open', e)
      inu.ui.toast(`Video feed failed to start: ${e}`)
    }
  },
})
