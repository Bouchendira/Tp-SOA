export type AssistantMode =
  | 'location'
  | 'vente'
  | 'stock'
  | 'client'
  | 'machines'
  | 'maintenance'
  | 'categories'
  | 'audit';

export interface AssistantModeOption {
  id: AssistantMode;
  label: string;
  prompt: string;
}

export interface AssistantChatMessage {
  id: string;
  role: 'user' | 'assistant';
  content: string;
  failed?: boolean;
  retryQuery?: string;
  retryHistory?: AssistantChatMessage[];
  retryMode?: AssistantMode | null;
}
