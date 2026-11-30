export type DiaryMood = 'HAPPY' | 'CALM' | 'TIRED' | 'EXCITED'

export interface PetDiaryEntry {
  id: number
  title: string | null
  content: string
  mood: DiaryMood | null
  diaryDate: string
  mediaId: number | null
  postId: number | null
  coverUrl: string | null
  postTitle: string | null
  createdAt: string
  draft?: boolean
}

export interface DiaryCreateRequest {
  title?: string | null
  content: string
  mood?: DiaryMood | null
  diaryDate?: string | null
  mediaId?: number | null
  postId?: number | null
}
