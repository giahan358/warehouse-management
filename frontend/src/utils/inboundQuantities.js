// The API stores good units and damaged units separately.
export const countedQuantity = (good, damaged = 0) => good == null
  ? null : Math.round((Number(good) + Number(damaged ?? 0)) * 1000) / 1000

export const countedVariance = (expected, good, damaged = 0) => good == null
  ? null : Math.round((countedQuantity(good, damaged) - Number(expected)) * 1000) / 1000
