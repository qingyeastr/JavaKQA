import assert from 'node:assert/strict'
import test from 'node:test'
import { renderMarkdown } from './markdown.js'

test('renders fenced code blocks with a language class', () => {
  const html = renderMarkdown('```java\nList<String> names = new ArrayList<>();\n```')
  assert.match(html, /<pre class="md-code"><code class="language-java">/)
  assert.match(html, /List&lt;String&gt; names/)
  assert.ok(!html.includes('```'))
})

test('renders inline markdown, lists and headings', () => {
  const html = renderMarkdown('## 结论\n\n这里是 **重点** 和 `@Conditional`。\n\n- 第一项\n- 第二项')
  assert.match(html, /<h2 class="md-heading">结论<\/h2>/)
  assert.match(html, /<strong>重点<\/strong>/)
  assert.match(html, /<code>@Conditional<\/code>/)
  assert.match(html, /<ul class="md-list"><li>第一项<\/li><li>第二项<\/li><\/ul>/)
})

test('escapes model output instead of letting HTML through', () => {
  const html = renderMarkdown('<script>alert(1)</script> **ok**')
  assert.ok(!html.includes('<script>'))
  assert.match(html, /&lt;script&gt;alert\(1\)&lt;\/script&gt;/)
  assert.match(html, /<strong>ok<\/strong>/)
})

test('keeps paragraph line breaks and renders blockquotes', () => {
  const html = renderMarkdown('第一行\n第二行\n\n> 一条引用')
  assert.match(html, /<p>第一行<br>第二行<\/p>/)
  assert.match(html, /<blockquote>一条引用<\/blockquote>/)
})

test('keeps ordered list numbering when items are separated by blank lines', () => {
  const html = renderMarkdown('1. 第一项\n\n2. 第二项')
  assert.match(html, /<ol class="md-list">/)
  assert.match(html, /<ol class="md-list" start="2">/)
})
