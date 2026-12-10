import { defineConfig } from '@inugram/cli'

export default defineConfig({
  outDir: 'dist',
  manifest: {
    author: 'entinyflow',
  },
  plugins: {
    videofeed: 'src/videofeed/index.ts',
  },
})
