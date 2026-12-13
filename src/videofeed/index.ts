import feedDex from '../assets/feed.dex'

export const manifest = {
  id: 'app.entinyflow.videofeed',
  name: 'Video Feed',
  version: '0.1.0',
  description: {
    en: 'A TikTok-style vertical video feed built from the videos in your groups and channels',
    uk: 'Стрічка відео у стилі TikTok з відео ваших груп і каналів',
    zh: '从群组和频道视频构建的 TikTok 风格竖屏视频流',
  },
  grants: ['account.read', 'unsafe.jvm'],
} satisfies inu.Manifest

let dexLoaded = false

function ensureDex(): void {
  if (dexLoaded) return
  inu.jvm.loadDex(feedDex)
  dexLoaded = true
}

function feedLabel(ctx: inu.ActionContext): string {
  let base = 'Video feed'
  try {
    const iso = String(inu.jvm.cls('org.telegram.messenger.LocaleController').callStatic('getLocaleStringIso639') ?? '')
    if (iso === 'uk') base = 'Стрічка відео'
    else if (iso.startsWith('zh')) base = '视频流'
  } catch {
    // locale lookup is best-effort
  }
  return ctx.account.isCurrent() ? base : `${base} (${ctx.account.userId})`
}

inu.registerGlobalAction({
  id: 'videofeed.open',
  text: (ctx) => feedLabel(ctx),
  icon: inu.android.resourceIcon('msg_video'),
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
