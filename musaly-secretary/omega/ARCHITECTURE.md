# Current architecture and scope

Android local Activity (RTL) → explicit intent router → preview/save local drafts → task list/search and summaries. Native delegated SpeechRecognizer and TTS only after user action/notice; optional providers may process data externally. AdenSchedule and ReminderReceiver handle daily local review notifications. App-private preferences remain unencrypted. No general AI inference, external tools, ERP credentials, cloud memory, or hidden phone controls.

Future modular interfaces should preserve local functionality and require independently tested data protection, user consent, and scoped read-only service integrations. Do not treat a new provider adapter as a live integration.
