# Calendar Redirector

Experimental Android intent handler for opening Google Calendar from Xiaomi calendar widget actions.

> Status: proof-of-concept. The Xiaomi launcher currently calls `ContentResolver.getType(content://com.android.calendar/view/4)` and displays Xiaomi Market's preloaded-app installation prompt. A normal `ACTION_VIEW` resolver does not currently select Google Calendar. This project alone cannot intercept a content-provider lookup; Android does not route `ContentResolver.getType()` through an `ACTION_VIEW` activity intent filter.

The next implementation step is to identify a supported interception mechanism for the Xiaomi launcher/MAML click action. Do not install this as a fix until that behavior has been verified.