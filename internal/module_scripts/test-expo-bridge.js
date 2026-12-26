// Test-only native boundary: the native React Native host is absent in JS unit tests.
class NativeModule {}

const requireOptionalNativeModule = jest.fn(() => null);
const requireNativeView = jest.fn(() => function MockNativeView() {
  return null;
});

module.exports = { NativeModule, requireOptionalNativeModule, requireNativeView };
