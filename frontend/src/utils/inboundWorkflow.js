export const hasReceivingDock = (receipt) => {
  const dock = String(receipt?.dockCode ?? receipt?.dock ?? '').trim()
  return Boolean(dock) && !['—', '--', '-'].includes(dock)
}

export const canCountReceipt = (receipt) => receipt?.status === 'RECEIVING' && hasReceivingDock(receipt)
