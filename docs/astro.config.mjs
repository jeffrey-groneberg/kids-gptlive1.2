import {satteri} from '@astrojs/markdown-satteri';
import starlight from '@astrojs/starlight';
import {defineConfig} from 'astro/config';
import linksValidator from 'starlight-links-validator';

const base = '/kids-gptlive1.2/';
const pages = new URL('./src/content/docs/', import.meta.url).href;

/** Links between the pages are links to files, so that they also work on GitHub. Here they become addresses of this site. */
const linksBetweenPages = ({fileURL}) => fileURL && {
  name: 'links-between-pages',
  link(node, context) {
    const {href} = new URL(node.url, fileURL);
    if (href.startsWith(pages)) context.setProperty(node, 'url', href.replace(pages, base).replace(/\.mdx?(?=#|$)/, '/'));
  },
};

export default defineConfig({
  site: 'https://jeffrey-groneberg.github.io',
  base,
  markdown: {processor: satteri({mdastPlugins: [linksBetweenPages]})},
  integrations: [
    starlight({
      title: 'Kids GPT Live',
      description: 'A voice assistant for children that shows what it talks about, built with GPT-Live-1.2 and a second model that directs the pictures.',
      logo: {src: './src/assets/drop.svg'},
      favicon: '/icon.svg',
      customCss: ['@fontsource/andika/latin-400.css', '@fontsource/andika/latin-700.css', './src/styles/custom.css'],
      // The build fails if a link inside the guide leads nowhere.
      plugins: [linksValidator()],
      sidebar: [
        {
          label: 'Set it up',
          items: ['getting-started/azure-prerequisites', 'getting-started/deploy-to-azure', 'getting-started/run-locally', 'getting-started/show-it'],
        },
        {
          label: 'How it works',
          items: ['concepts/two-models', 'concepts/conversation', 'concepts/pictures'],
        },
        {
          label: 'Run it responsibly',
          items: ['operate/sessions-and-costs', 'operate/security', 'operate/privacy-and-limits', 'operate/troubleshooting'],
        },
        {label: 'Change it', items: ['develop/code', 'develop/shapes', 'develop/tests-and-evals']},
      ],
    }),
  ],
});
