import { useCallback, useEffect, useState } from 'react'
import * as blocksApi from '../api/blocks'

// Loads and edits the time blocks of ONE schedule.
// The grid is mounted with key={scheduleID}, so switching schedules remounts it and starts fresh.
// addBlock / editBlock / removeBlock throw on failure so the dialog can show the message.
export function useBlocks(scheduleId) {
  const [blocks, setBlocks] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    let cancelled = false
    blocksApi
      .listBlocks(scheduleId)
      .then((list) => {
        if (cancelled) return
        setBlocks(list)
        setLoading(false)
      })
      .catch((e) => {
        if (cancelled) return
        setError(e.message)
        setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [scheduleId, reloadKey])

  const retry = useCallback(() => {
    setError('')
    setLoading(true)
    setReloadKey((k) => k + 1)
  }, [])

  const addBlock = useCallback(
    async (data) => {
      const created = await blocksApi.createBlock({ ...data, scheduleID: scheduleId })
      setBlocks((prev) => [...prev, created])
      return created
    },
    [scheduleId],
  )

  const editBlock = useCallback(
    async (blockId, data) => {
      const updated = await blocksApi.updateBlock(blockId, { ...data, scheduleID: scheduleId })
      setBlocks((prev) => prev.map((b) => (b.blockID === blockId ? updated : b)))
      return updated
    },
    [scheduleId],
  )

  const removeBlock = useCallback(async (blockId) => {
    await blocksApi.deleteBlock(blockId)
    setBlocks((prev) => prev.filter((b) => b.blockID !== blockId))
  }, [])

  return { blocks, loading, error, retry, addBlock, editBlock, removeBlock }
}
