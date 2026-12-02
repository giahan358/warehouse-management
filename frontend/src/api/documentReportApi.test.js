import { afterEach, describe, expect, it, vi } from 'vitest'
import axiosClient from './axiosClient'
import { downloadDocumentPdf } from './documentReportApi'

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('PDF document downloads', () => {
  it('decodes JSON errors delivered as blobs so the UI can display their cause', async () => {
    const data = { error: { code: 'PDF_GENERATION_FAILED', message: 'Không thể tạo PDF chứng từ.' } }
    const blob = new Blob([JSON.stringify(data)], { type: 'application/json' })
    // jsdom Blob does not implement text() in every supported version.
    blob.text = async () => JSON.stringify(data)
    const error = { response: { status: 500, data: blob } }
    vi.spyOn(axiosClient, 'get').mockRejectedValue(error)
    await expect(downloadDocumentPdf('/invoices/1/pdf', 'hoa-don.pdf')).rejects.toMatchObject({
      response: { data },
    })
  })

  it('downloads authenticated PDF response and delays releasing the object URL', async () => {
    vi.useFakeTimers()
    const blob = new Blob(['%PDF-1.5'], { type: 'application/pdf' })
    vi.spyOn(axiosClient, 'get').mockResolvedValue({ data: blob })
    const createObjectURL = vi.fn(() => 'blob:pdf')
    const revokeObjectURL = vi.fn()
    vi.stubGlobal('URL', { createObjectURL, revokeObjectURL })
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    await downloadDocumentPdf('/invoices/1/pdf', 'hoa-don.pdf')
    expect(axiosClient.get).toHaveBeenCalledWith('/invoices/1/pdf', { responseType: 'blob' })
    expect(click).toHaveBeenCalledOnce()
    expect(revokeObjectURL).not.toHaveBeenCalled()
    vi.runAllTimers()
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:pdf')
  })
})
