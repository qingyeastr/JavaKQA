const ESCAPE_MAP = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#39;',
}

function escapeHtml(value) {
  return String(value).replace(/[&<>"']/g, (character) => ESCAPE_MAP[character])
}

function renderInline(text) {
  const codeSpans = []
  let value = text.replace(/`([^`\n]+)`/g, (_match, code) => {
    const token = `\u0000${codeSpans.length}\u0000`
    codeSpans.push(`<code>${escapeHtml(code)}</code>`)
    return token
  })
  value = escapeHtml(value)
  value = value.replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
  value = value.replace(/\*([^*\n]+)\*/g, '<em>$1</em>')
  value = value.replace(/~~([^~\n]+)~~/g, '<del>$1</del>')
  value = value.replace(
    /\[([^\]\n]+)\]\((https?:\/\/[^\s)]+)\)/g,
    '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>',
  )
  return value.replace(/\u0000(\d+)\u0000/g, (_match, index) => codeSpans[Number(index)] || '')
}

function isBlockStart(line) {
  const trimmed = line.trim()
  return (
    /^(`{3,}|~{3,})/.test(trimmed) ||
    /^#{1,6}\s+/.test(trimmed) ||
    /^[-*+]\s+/.test(trimmed) ||
    /^\d+[.)]\s+/.test(trimmed) ||
    /^>\s?/.test(trimmed) ||
    /^(-{3,}|_{3,}|\*{3,})$/.test(trimmed)
  )
}

/**
 * 只渲染对话需要的 Markdown 子集。输入先转义，所有标签由这里生成，避免模型输出变成任意 HTML。
 */
export function renderMarkdown(source) {
  const text = String(source ?? '')
    .replace(/\r\n?/g, '\n')
    .replace(/\u0000/g, '')
  const lines = text.split('\n')
  const html = []
  let index = 0

  while (index < lines.length) {
    const line = lines[index]
    const trimmed = line.trim()
    if (!trimmed) {
      index += 1
      continue
    }

    const fence = line.match(/^\s*(`{3,}|~{3,})\s*([A-Za-z0-9_+-]*)\s*$/)
    if (fence) {
      const marker = fence[1]
      const language = fence[2].replace(/[^A-Za-z0-9_+-]/g, '')
      const code = []
      index += 1
      while (index < lines.length && !lines[index].trim().startsWith(marker)) {
        code.push(lines[index])
        index += 1
      }
      index += 1
      const languageClass = language ? ` class="language-${language}"` : ''
      html.push(
        `<pre class="md-code"><code${languageClass}>${escapeHtml(code.join('\n'))}</code></pre>`,
      )
      continue
    }

    const heading = line.match(/^\s{0,3}(#{1,6})\s+(.*)$/)
    if (heading) {
      const level = Math.min(heading[1].length, 4)
      html.push(`<h${level} class="md-heading">${renderInline(heading[2])}</h${level}>`)
      index += 1
      continue
    }

    if (/^\s*[-*+]\s+/.test(line)) {
      const items = []
      while (index < lines.length && /^\s*[-*+]\s+/.test(lines[index])) {
        items.push(lines[index].replace(/^\s*[-*+]\s+/, ''))
        index += 1
      }
      html.push(`<ul class="md-list">${items.map((item) => `<li>${renderInline(item)}</li>`).join('')}</ul>`)
      continue
    }

    if (/^\s*\d+[.)]\s+/.test(line)) {
      const items = []
      const start = Number(lines[index].match(/^\s*(\d+)[.)]\s+/)[1])
      while (index < lines.length && /^\s*\d+[.)]\s+/.test(lines[index])) {
        items.push(lines[index].replace(/^\s*\d+[.)]\s+/, ''))
        index += 1
      }
      const startAttribute = start > 1 ? ` start="${start}"` : ''
      html.push(
        `<ol class="md-list"${startAttribute}>${items.map((item) => `<li>${renderInline(item)}</li>`).join('')}</ol>`,
      )
      continue
    }

    if (/^\s*>\s?/.test(line)) {
      const quote = []
      while (index < lines.length && /^\s*>\s?/.test(lines[index])) {
        quote.push(lines[index].replace(/^\s*>\s?/, ''))
        index += 1
      }
      html.push(`<blockquote>${quote.map(renderInline).join('<br>')}</blockquote>`)
      continue
    }

    if (/^(-{3,}|_{3,}|\*{3,})$/.test(trimmed)) {
      html.push('<hr>')
      index += 1
      continue
    }

    const paragraph = []
    while (index < lines.length && lines[index].trim() && !isBlockStart(lines[index])) {
      paragraph.push(lines[index])
      index += 1
    }
    html.push(`<p>${paragraph.map(renderInline).join('<br>')}</p>`)
  }

  return html.join('\n')
}
