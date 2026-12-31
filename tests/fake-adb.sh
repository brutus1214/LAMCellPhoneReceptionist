#!/bin/sh
case "$*" in
 'start-server') exit 0 ;;
 'devices')
  printf 'List of devices attached\n'
  case "$LAM_TEST_SCENARIO" in
   none) ;;
   multiple) printf 'TEST01\tdevice\nTEST02\tdevice\n' ;;
   unauthorized) printf 'TEST01\tunauthorized\n' ;;
   *) printf 'TEST01\tdevice\n' ;;
  esac
  exit 0 ;;
 *'shell getprop ro.build.version.sdk') printf '35\n'; exit 0 ;;
 *'install -r '*)
  if [ "$LAM_TEST_SCENARIO" = 'install-failure' ]; then printf 'INSTALL_FAILED_UPDATE_INCOMPATIBLE\n'; exit 1; fi
  printf 'Success\n'; exit 0 ;;
 *'shell am start -n '*) printf 'Starting app\n'; exit 0 ;;
 *) printf 'Unexpected mock adb command\n'; exit 1 ;;
esac
