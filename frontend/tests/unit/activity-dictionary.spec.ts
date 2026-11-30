import {it,expect} from 'vitest'
import {readFileSync} from 'node:fs'
import {ACTIVITIES,activityLabel} from '@/lib/activities'
it('matches server names, labels, duration and scenes',()=>{const java=readFileSync('../backend/src/main/java/com/pixroom/world/ActivityType.java','utf8');const rows=[...java.matchAll(/(\w+)\("([^"]+)",(\d+),Set.of\(([^)]*)\)\)/g)];expect(rows.length).toBe(Object.keys(ACTIVITIES).length);for(const [,type,label,duration,scenes] of rows){const a=ACTIVITIES[type as keyof typeof ACTIVITIES];expect(a.label).toBe(label);expect(a.durationMs).toBe(Number(duration));expect(a.scenes).toEqual([...scenes!.matchAll(/"([^"]+)"/g)].map(m=>m[1]))}expect(activityLabel('UNKNOWN')).toBe('UNKNOWN')})
