import { Fragment, type ReactNode } from 'react'
import { safeNewsLink } from './news'

// Deliberately small Markdown subset. Everything else stays React-escaped text.
function inline(text: string): ReactNode[] {
  return text.split(/(\*\*[^*\n]+\*\*|\[[^\]\n]+\]\([^\s)]*\))/g).map((part, i) => {
    if (part.startsWith('**') && part.endsWith('**')) return <strong key={i}>{part.slice(2, -2)}</strong>
    const link = /^\[([^\]]+)\]\(([^)]*)\)$/.exec(part)
    if (link && safeNewsLink(link[2])) return <a key={i} href={link[2]} rel="noopener noreferrer">{link[1]}</a>
    return <Fragment key={i}>{part}</Fragment>
  })
}
export function NewsContent({ content }: { content: string }) {
  return <div className="news-body">{content.replaceAll('\r\n', '\n').split(/\n\s*\n/).map((block, i) => {
    if (/^#{1,3} /.test(block)) return <h2 key={i}>{inline(block.replace(/^#{1,3} /, ''))}</h2>
    const lines = block.split('\n')
    if (lines.every(line => /^[-*] /.test(line))) return <ul key={i}>{lines.map((line, n) => <li key={n}>{inline(line.slice(2))}</li>)}</ul>
    return <p key={i}>{inline(block)}</p>
  })}</div>
}
