import { readFile, writeFile } from 'node:fs/promises'
const notices = [
  await readFile('../LICENSE','utf8'),
  'Voltstead uses Kotlin, kotlinx.coroutines, kotlinx.serialization, AndroidX and ZXing under Apache License 2.0. The full license is included below.'
]
const files = ['@fontsource-variable/inter/LICENSE','lucide-react/LICENSE','react/LICENSE','react-dom/LICENSE',
  'scheduler/LICENSE','echarts/NOTICE','echarts/LICENSE','echarts/licenses/LICENSE-d3','zrender/LICENSE',
  'tslib/CopyrightNotice.txt','tslib/LICENSE.txt','tailwindcss/LICENSE']
for (const file of files) {
  notices.push(file+'\n\n'+await readFile('node_modules/'+file,'utf8'))
}
await writeFile('dist/notices.txt',notices.join('\n\n----------------------------------------\n\n'))
