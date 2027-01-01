#!/usr/bin/env bash
set -euo pipefail
mkdir -p classes
d=musaly-secretary/app/src/main/java/com/musaly/secretary
javac -encoding UTF-8 -d classes musaly-secretary-native-generation-probe/app/src/main/java/com/musaly/nativechat/LocalNative.java \
 "$d"/{AdenSchedule,Agenda,Draft,Assistant,UnifiedRequestRouter,UnifiedConversationController,ConversationSession,PlanProposal,ModelProvider,PlanProtocol,ManualPlanInput,ConfirmedPlanningContext,ConstraintPlanner}.java musaly-secretary/qa/Qualification.java
