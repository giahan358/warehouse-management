import axiosClient from './internalClient'
import { unwrapApi } from './apiResponse'

const path = (receiptId, itemId) => `/inbound-receipts/${receiptId}/items/${itemId}/attachments`
export const getAll = async (receiptId, itemId) => unwrapApi(await axiosClient.get(path(receiptId,itemId))) ?? []
export const upload = async (receiptId,itemId,file,caption) => { const data=new FormData();data.append('file',file);if(caption)data.append('caption',caption);return unwrapApi(await axiosClient.post(path(receiptId,itemId),data,{headers:{'Content-Type':'multipart/form-data'}})) }
export const remove = async (receiptId,itemId,attachmentId) => unwrapApi(await axiosClient.delete(`${path(receiptId,itemId)}/${attachmentId}`))
export const getFile = async (receiptId,itemId,attachmentId) => (await axiosClient.get(`${path(receiptId,itemId)}/${attachmentId}/download`,{responseType:'blob'})).data
export const download = async (receiptId,itemId,attachmentId,name) => { const response=await axiosClient.get(`${path(receiptId,itemId)}/${attachmentId}/download`,{responseType:'blob'});const url=URL.createObjectURL(response.data);const a=document.createElement('a');a.href=url;a.download=name;a.click();URL.revokeObjectURL(url) }
export default { getAll, upload, remove, getFile, download }
