import { defineConfig } from 'vite'
import { writeFileSync, appendFileSync } from 'node:fs'
export default defineConfig({
  plugins: [
    {
      name: 'sitemap',
      apply: 'build',
      closeBundle() {
        const site = new URL(
          process.env.SITE_URL ||
            process.env.URL ||
            (process.env.VERCEL_PROJECT_PRODUCTION_URL
              ? 'https://' + process.env.VERCEL_PROJECT_PRODUCTION_URL
              : 'http://localhost:4173'),
        ).origin
        writeFileSync(
          'dist/sitemap.xml',
          '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9"><url><loc>' +
            site +
            '/</loc></url></urlset>',
        )
        appendFileSync(
          'dist/robots.txt',
          '\nSitemap: ' + site + '/sitemap.xml\n',
        )
      },
    },
  ],
})
