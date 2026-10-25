import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { dataSource } from '../../shared/data/config'
import { customerService } from './customerService'
export function useCustomer(enabled = true) { return useQuery({ enabled, queryKey: ['customer', dataSource], queryFn: ({ signal }) => customerService.load(signal), retry: false, staleTime: 0, refetchOnWindowFocus: false }) }
export function useAction() {
 const [busy, setBusy] = useState(false), [message, setMessage] = useState(''), inFlight = useRef(false), mounted = useRef(false)
 useEffect(() => { mounted.current = true; return () => { mounted.current = false } }, [])
 async function run(action: () => void | Promise<void>) { if (inFlight.current) return; inFlight.current = true; setBusy(true); setMessage(''); try { await action() } catch (e) { if (mounted.current) setMessage(e instanceof Error ? e.message : 'Chưa thể xử lý.') } finally { inFlight.current = false; if (mounted.current) setBusy(false) } }
 return { busy, message, run, setMessage }
}
export const money = (amount: number) => amount.toLocaleString('vi-VN') + ' ₫'
export const showTime = (value: string) => new Date(value).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric' })
