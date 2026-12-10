# Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
# SPDX-License-Identifier: Apache-2.0
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

# Records the Vega device log for clearLogs and assertLogs (see VegaLogCapture.kt), on the device, in the background.
# `loggingctl log -f -S now` (Vega loggingctl docs: follow, since "now") appends every line logged from now on to $C.txt;
# its PID goes to $C.lc. Only a loggingctl still running after a second counts as a recording: one that can't start
# (missing, or refused) exits at once, and then this exits without a PID file, so clearLogs fails with its error.
# $C.pid names this shell, which leads the process group, and stays after the recording stops so that the session that
# started it can tell it is its own. A watchdog stops the recording after an hour of uptime (not the wall clock, which
# can jump when the TV sets its time) or at 16 MB and notes why in $C.err.
# VegaLogCapture sets C (the files are /tmp/maestro-log-capture/capture.*, in a directory of the shell user's own),
# starts this in a new session so it outlives the vda shell, stops it on the next clearLogs, and the CLI session that
# started it stops it and deletes its files when the session closes.
# VegaLogCapture strips the comments and runs the rest with bash -c and single quotes, so the code must not use them.
: > $C.txt
loggingctl log -f -S now >> $C.txt 2>> $C.err &
lc=$!
echo $lc > $C.lc
sleep 1
kill -0 $lc 2>/dev/null || exit 0
echo $$ > $C.pid
read up rest < /proc/uptime
end=$(( ${up%.*} + 3600 ))
while kill -0 $lc 2>/dev/null; do
    read up rest < /proc/uptime
    if [ ${up%.*} -ge $end ]; then echo "stopped after an hour" >> $C.err; break; fi
    if [ $(wc -c < $C.txt) -ge 16777216 ]; then echo "stopped at 16 MB" >> $C.err; break; fi
    sleep 2
done
kill -- -$$
