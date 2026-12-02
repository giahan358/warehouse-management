import axiosClient from './axiosClient'

export async function downloadDocumentPdf(path, filename) {
  let response
  try {
    response = await axiosClient.get(path, { responseType: 'blob' })
  } catch (error) {
    // Axios returns error JSON as a Blob too when responseType is blob.
    if (error.response?.data instanceof Blob) {
      try {
        error.response.data = JSON.parse(await error.response.data.text())
      } catch { /* preserve the original network/HTTP error */ }
    }
    throw error
  }
  const url = URL.createObjectURL(response.data)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  // Let the browser start reading the download before releasing its URL.
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
