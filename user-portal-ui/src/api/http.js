export class ApiError extends Error {
  constructor(message, status = 0, code = null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

export async function requestJson(url, options = {}) {
  const headers = { Accept: 'application/json', ...(options.headers || {}) }
  let body = options.body
  if (body !== undefined && body !== null && typeof body !== 'string') {
    body = JSON.stringify(body)
    headers['Content-Type'] = 'application/json'
  }

  let response
  try {
    response = await fetch(url, {
      method: options.method || 'GET',
      headers,
      body,
      credentials: 'same-origin',
    })
  } catch {
    throw new ApiError('网络连接失败，请检查服务是否启动。', 0, 'NETWORK_ERROR')
  }

  if (response.status === 204) {
    return null
  }

  const contentType = response.headers.get('content-type') || ''
  if (!contentType.includes('application/json')) {
    if (response.redirected) {
      throw new ApiError('登录已失效，请重新登录。', 401, 'SESSION_EXPIRED')
    }
    throw new ApiError('服务返回了非 JSON 响应，请稍后重试。', response.status, 'INVALID_RESPONSE')
  }

  let payload = null
  try {
    payload = await response.json()
  } catch {
    payload = null
  }

  if (!response.ok) {
    throw new ApiError(
      payload?.message || `请求失败（${response.status}）`,
      response.status,
      payload?.code || null,
    )
  }
  return payload
}
