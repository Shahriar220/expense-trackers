// The assistant's model: Gemma 4 E2B, the same one the Android app offers, run by Google's LiteRT-LM on
// this computer's graphics card (WebGPU). It's free: no key, no account, no server. The model comes once
// from Hugging Face (Apache 2.0) and the runtime from jsDelivr; questions and entries go to neither.
import type { Engine } from '@litert-lm/core'
import type { LlmEngine, Turn } from '../core/assistant'

export const MODEL_LABEL = 'Gemma 4 E2B'
export const MODEL_SIZE_LABEL = '2.3 GB'
// Pinned to a commit, so an update to the repo never triggers a new download by surprise.
const MODEL_URL = 'https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/2e12bfd869b2962984f97a1f2a26807316d534cc/gemma-4-E2B-it-gpu.litertlm'

/** Prompt + history + reply. The system prompt is about 1,500 tokens. */
const MAX_TOKENS = 4096
const MAX_OUTPUT = 256

// Loaded on demand: most visits never open the assistant.
const core = () => import('@litert-lm/core')
const cacheLib = () => import('@litert-lm/core/model-cache')

/** Why this browser can't run the model, or null when it can. */
export async function whyUnsupported(): Promise<string | null> {
  const nav = navigator as Navigator & { gpu?: { requestAdapter(): Promise<unknown> }; storageBuckets?: unknown }
  // Without Storage Buckets the runtime can't keep the model, and would download it on every visit.
  if (!nav.gpu || !nav.storageBuckets) return 'The smarter model needs Chrome or Edge on a computer.'
  if (/Android|iPhone|iPad|Mobile/i.test(navigator.userAgent)) return 'The smarter model needs Chrome or Edge on a computer. On an Android phone, use the app.'
  const adapter = await nav.gpu.requestAdapter().catch(() => null)
  return adapter ? null : "This computer's graphics card can't run the smarter model."
}

export async function isDownloaded(): Promise<boolean> {
  const { getDefaultModelCache } = await cacheLib()
  return (await getDefaultModelCache()?.list())?.some((m) => m.key === MODEL_URL) ?? false
}

/** Downloads the model and keeps it in the browser's storage. */
export async function download(onProgress: (ratio: number) => void, signal: AbortSignal) {
  const { quota = Infinity, usage = 0 } = (await navigator.storage?.estimate?.()) ?? {}
  if (quota - usage < 2.6e9) throw new Error(`There isn't enough free space for the model (${MODEL_SIZE_LABEL}).`)
  const { prefetchModel } = await cacheLib()
  await prefetchModel(MODEL_URL, {
    signal, onProgress: ({ loadedBytes, totalBytes }) => onProgress(loadedBytes / (totalBytes ?? 2.34e9)),
  })
}

export async function remove() {
  const { getDefaultModelCache } = await cacheLib()
  await getDefaultModelCache()?.delete(MODEL_URL)
}

export interface LoadedModel extends LlmEngine { close(): Promise<void> }

/** Loads the downloaded model into graphics memory. Takes several seconds. */
export async function load(): Promise<LoadedModel> {
  const { Engine } = await core()
  return new BrowserModel(await Engine.create({ model: MODEL_URL, maxNumTokens: MAX_TOKENS }))
}

class BrowserModel implements LoadedModel {
  private readonly engine: Engine
  constructor(engine: Engine) { this.engine = engine }

  async generate(system: string, turns: Turn[]): Promise<string> {
    const chat = await this.engine.createConversation({
      systemMessage: system,
      initialMessages: turns.slice(0, -1).map((t) => ({ role: t.fromUser ? 'user' : 'model', content: t.text })),
      // We want the same tool for the same question, not creativity.
      sessionConfig: { samplerParams: { k: 1, p: 1, temperature: 0, seed: 1 }, maxOutputTokens: MAX_OUTPUT },
      thinkingConfig: { enableThinking: false, thinkingTokenBudget: 0 },
    })
    try {
      const { content } = await chat.sendMessage(turns[turns.length - 1].text)
      const text = typeof content === 'string' ? content : (content ?? []).map((c) => (c.type === 'text' ? c.text : '')).join('')
      return text.trim()
    } finally {
      await chat.close()
    }
  }

  close() { return this.engine.close() }
}
