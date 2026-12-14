# Windows PowerShell 7. Use only with a disposable Tracker35 and local demo services.
# Stream Ethernet frames through a private pipe. Never persist packets or print payloads.
param([ValidateSet('5554','5556')][string]$EmulatorPort = '5554')
$ErrorActionPreference = 'Stop'
$devices = adb devices
if ($LASTEXITCODE -or $devices -match "^emulator-$EmulatorPort\s") { throw "Require free emulator-$EmulatorPort" }
$name = "lab-$([Guid]::NewGuid())"
$options = [IO.Pipes.PipeOptions]::Asynchronous -bor [IO.Pipes.PipeOptions]::CurrentUserOnly
$pipe = [IO.Pipes.NamedPipeServerStream]::new($name, [IO.Pipes.PipeDirection]::In, 1,
    [IO.Pipes.PipeTransmissionMode]::Byte, $options)
$counts = @{ txPackets=0; txBytes=0; rxPackets=0; rxBytes=0; auth=0; firestore=0; otherFrames=0 }
$flows = @{}
$checkpoints = 0
try {
    $ready = $pipe.WaitForConnectionAsync()
    $arguments = "-avd Tracker35 -no-window -no-audio -no-snapshot -read-only -port $EmulatorPort -gpu swiftshader_indirect -tcpdump \\.\pipe\$name"
    Start-Process -FilePath (Get-Command emulator.exe).Source -ArgumentList $arguments -WindowStyle Hidden
    if (!$ready.Wait(30000)) { throw 'Emulator did not connect to the private pipe' }
    $reader = [IO.BinaryReader]::new($pipe)
    $header = $reader.ReadBytes(24)
    if ($header.Length -ne 24 -or [BitConverter]::ToString($header,0,4) -ne 'D4-C3-B2-A1' -or
        [BitConverter]::ToUInt32($header,20) -ne 1) { throw 'Expected little-endian Ethernet PCAP' }
    'Connected. Disable Location and virtual Wi-Fi before launching the lab.'
    while ($true) {
        $record = $reader.ReadBytes(16)
        if (!$record.Length) { break }
        if ($record.Length -ne 16) { throw 'Incomplete packet header' }
        $size = [BitConverter]::ToUInt32($record,8)
        if ($size -gt 65536 -or $size -lt 14) { throw 'Invalid packet length' }
        $frame = $reader.ReadBytes($size)
        try {
            if ($frame.Length -ne $size) { throw 'Incomplete packet' }
            $counts.otherFrames++
            if ($size -lt 54 -or $frame[12] -ne 8 -or $frame[13] -ne 0 -or $frame[23] -ne 6) { continue }
            $tcp = 14 + 4 * ($frame[14] -band 15)
            if ($tcp -lt 34 -or $tcp + 20 -gt $size -or ($frame[20] -band 63) -or $frame[21]) { continue }
            $bytes = 256 * [int]$frame[16] + $frame[17]
            $source = $frame[26..29] -join '.'
            $dest = $frame[30..33] -join '.'
            if ($source -eq '10.0.2.15' -and $dest -eq '10.0.2.2') {
                $port = 256 * [int]$frame[$tcp+2] + $frame[$tcp+3]
                # A separate shell UID sends a loopback marker. Use packet order, since
                # pipe buffering can delay delivery and the two clocks are independent.
                if ($port -eq 49321 -and ($frame[$tcp+13] -band 18) -eq 2) {
                    $checkpoints++
                    "Boundary $checkpoints rx $($counts.rxPackets) $($counts.rxBytes) tx $($counts.txPackets) $($counts.txBytes)"
                    continue
                }
                if ($port -eq 9099) { $counts.auth++ }
                elseif ($port -eq 8080) { $counts.firestore++ }
                else { continue }
                $counts.txPackets++
                $counts.txBytes += $bytes
                $local = 256 * [int]$frame[$tcp] + $frame[$tcp+1]
                $direction = 'tx'
            } elseif ($source -eq '10.0.2.2' -and $dest -eq '10.0.2.15') {
                $port = 256 * [int]$frame[$tcp] + $frame[$tcp+1]
                if ($port -notin 8080,9099) { continue }
                $counts.rxPackets++
                $counts.rxBytes += $bytes
                $local = 256 * [int]$frame[$tcp+2] + $frame[$tcp+3]
                $direction = 'rx'
            } else { continue }
            # Correlate packets in memory only. Never print ephemeral ports or payloads.
            $key = "$port/$local"
            if (!$flows.ContainsKey($key)) {
                $flows[$key] = @{ service=$port; tx=0; rx=0; txBytes=0; rxBytes=0; close=''; syn=0;
                    txFull=0; rxFull=0; lastTx=0; lastRx=0; tailPackets=0; tailBytes=0;
                    idlePackets=0; idleBytes=0; sentAt=$null; pendingIdle=$false;
                    resetAfterIdle=0; idlePhase=$null }
            }
            $flow = $flows[$key]
            $flow[$direction]++
            $flow[$direction + 'Bytes'] += $bytes
            # Count inbound bytes after the last outbound packet on each connection.
            # A trailing packet alone does not imply loss or a missing acknowledgement.
            $seconds = [BitConverter]::ToUInt32($record,0)
            $flags = $frame[$tcp+13]
            # Require adjacency on the same connection, not merely a later reset.
            if ($flow.pendingIdle -and $direction -eq 'tx' -and ($flags -band 4)) {
                $flow.resetAfterIdle++
            }
            $flow.pendingIdle = $false
            if ($direction -eq 'tx') {
                $flow.sentAt = $seconds
                $flow.lastTx = $checkpoints
                $flow.tailPackets = 0
                $flow.tailBytes = 0
            } else {
                if ($null -ne $flow.sentAt -and $seconds -ge $flow.sentAt + 90) {
                    $flow.idlePackets++
                    $flow.idleBytes += $bytes
                    $flow.pendingIdle = $true
                    $flow.idlePhase = $checkpoints
                }
                $flow.lastRx = $checkpoints
                $flow.tailPackets++
                $flow.tailBytes += $bytes
            }
            # Test the Android segmentation estimate against observed full frames.
            if ($bytes -eq 1500 -and $tcp -eq 34 -and ($frame[$tcp+12] -shr 4) -eq 5) {
                $flow[$direction + 'Full']++
            }
            if ($flags -band 2) { $flow.syn++ }
            if ($flags -band 5) {
                $event = if ($flags -band 4) { 'RST' } else { 'FIN' }
                $flow.close += " $direction$event($bytes)"
            } elseif ($flow.close) {
                $flow.close += " $direction($bytes)"
            }
            $counts.otherFrames--
        } finally { $frame.Clear() }
    }
    [pscustomobject]$counts
    if ($checkpoints) {
        $flows.Values | ForEach-Object { [pscustomobject]$_ } |
            Format-Table service,rx,lastTx,lastRx,tailPackets,tailBytes
        $flows.Values | Where-Object idlePackets | ForEach-Object { [pscustomobject]$_ } |
            Format-Table service,rx,idlePhase,idlePackets,idleBytes,resetAfterIdle
    }
    $flows.Values | ForEach-Object { [pscustomobject]$_ } |
        Format-Table service,syn,tx,txBytes,rx,rxBytes,txFull,rxFull,close -Wrap
    if (!$counts.auth -or !$counts.firestore -or !$counts.rxPackets) { throw 'Demo traffic coverage incomplete' }
} finally { $pipe.Dispose() }
