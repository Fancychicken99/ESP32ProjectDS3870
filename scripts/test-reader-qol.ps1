param([string]$JdkHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$scratch = Join-Path ([IO.Path]::GetTempPath()) ('rsvp-qol-' + [guid]::NewGuid())
New-Item -ItemType Directory -Path $scratch | Out-Null
try {
    @'
#include <cstddef>
#include <cstdio>
'@ | Set-Content (Join-Path $scratch 'Arduino.h')
    @'
#include "ReaderLocation.h"
#include <cassert>
#include <string>
int main() {
  ReaderLocation location;
  std::string text = "one two three";
  location.build(text.data(), text.size());
  assert(location.remaining(0) == 3);
  assert(location.remaining(4) == 2);
  assert(location.remaining(8) == 1);
  assert(location.remaining(text.size()) == 0);
  text.clear();
  for (int i = 0; i < 501; ++i) text += "word ";
  location.build(text.data(), text.size());
  assert(location.pages() == 3);
  assert(location.page(1250) == 2 && location.remaining(1250) == 251);
  assert(location.page(2500) == 3 && location.remaining(2500) == 1);
  text = "Chapter One\nhello\nCHAPTER TWO\nworld";
  location.build(text.data(), text.size());
  assert(location.chapterStart(0));
  assert(location.chapterStart(text.find("CHAPTER")));
  assert(!location.chapterStart(text.find("hello")));
  location.build("", 0);
  assert(location.pages() == 1 && location.remaining(0) == 0);
}
'@ | Set-Content (Join-Path $scratch 'location.cpp')
    & g++ -std=c++11 "-I$scratch" "-I$repo/firmware/RsvpDemo" (Join-Path $scratch 'location.cpp') -o (Join-Path $scratch 'location.exe')
    if ($LASTEXITCODE) { throw 'Reader location test compilation failed' }
    & (Join-Path $scratch 'location.exe')
    if ($LASTEXITCODE) { throw 'Reader location tests failed' }
    @'
package edu.tntech.ds3870.rsvpreaders;
import java.nio.*;
class BookUpload { static final int MAX_BYTES = 128 * 1024; }
class StatusTest {
  static void check(boolean value) { if (!value) throw new AssertionError(); }
  public static void main(String[] args) {
    byte[] packet = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
      .put((byte)1).put((byte)3).putInt(0xdeadbeef).putInt(131072)
      .putInt(45).putInt(900).putInt(250).putShort((short)500)
      .put((byte)3).put((byte)1).putShort((short)300).array();
    ReaderStatus status = ReaderStatus.parse(packet);
    check(status != null && status.loaded() && !status.finished());
    check(status.checksum == 0xdeadbeef && status.position == 45);
    check(status.pendingXp == 500 && status.activeSeconds == 900);
    check(status.remainingWords == 250 && status.wpm == 300);
    packet[1] = 5;
    check(ReaderStatus.parse(packet).finished());
    packet[1] = 13;
    check(!ReaderStatus.parse(packet).finished() && ReaderStatus.parse(packet).atStart());
    check(ReaderStatus.parse(null) == null);
    check(ReaderStatus.parse(new byte[27]) == null);
    packet[0] = 2;
    check(ReaderStatus.parse(packet) == null);
    packet[0] = 1;
    ByteBuffer data = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
    data.putInt(10, 131073);
    check(ReaderStatus.parse(packet) == null);
    data.putInt(10, 0).putShort(22, (short)501);
    check(ReaderStatus.parse(packet) == null);
    data.putShort(22, (short)0).putShort(26, (short)0);
    check(ReaderStatus.parse(packet) == null);
  }
}
'@ | Set-Content (Join-Path $scratch 'StatusTest.java')
    & "$JdkHome/bin/javac.exe" -d $scratch "$repo/android/rsvp/src/main/java/edu/tntech/ds3870/rsvpreaders/ReaderStatus.java" (Join-Path $scratch 'StatusTest.java')
    if ($LASTEXITCODE) { throw 'Reader status test compilation failed' }
    & "$JdkHome/bin/java.exe" -cp $scratch edu.tntech.ds3870.rsvpreaders.StatusTest
    if ($LASTEXITCODE) { throw 'Reader status tests failed' }
    Write-Output 'PASS reader location boundaries, chapter index, and BLE status validation'
} finally {
    # Only remove the unique temporary directory created by this test run.
    $resolvedScratch = [IO.Path]::GetFullPath($scratch)
    $tempRoot = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\')
    if ((Split-Path $resolvedScratch -Parent) -eq $tempRoot -and
        (Split-Path $resolvedScratch -Leaf) -like 'rsvp-qol-*') {
        Remove-Item -LiteralPath $resolvedScratch -Recurse -Force
    }
}
