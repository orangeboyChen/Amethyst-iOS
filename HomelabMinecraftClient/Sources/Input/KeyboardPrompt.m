#import <UIKit/UIKit.h>
#include <jni.h>

// Only the Java keyboard worker calls this function. UIKit always stays on its
// own main queue. Passing UTF-16 keeps Chinese IME compositions intact.
jstring JNICALL homelabReadText(JNIEnv *env, jclass cls, jstring initial, jboolean server) {
    @autoreleasepool {
        if (!initial || NSThread.isMainThread) return NULL;
        const jchar *chars = (*env)->GetStringChars(env,initial,NULL);
        if (!chars) return NULL;
        NSString *prefill = [[NSString alloc] initWithCharacters:chars length:(*env)->GetStringLength(env,initial)];
        (*env)->ReleaseStringChars(env,initial,chars);
        dispatch_semaphore_t finished = dispatch_semaphore_create(0);
        __block NSString *result = nil;
        dispatch_async(dispatch_get_main_queue(), ^{
            UIWindow *window = nil;
            for (UIScene *scene in UIApplication.sharedApplication.connectedScenes) {
                if (scene.activationState == UISceneActivationStateForegroundActive &&
                    [scene isKindOfClass:UIWindowScene.class]) {
                    window = ((UIWindowScene *)scene).keyWindow;
                    if (window) break;
                }
            }
            UIViewController *vc = window.rootViewController;
            if (!vc || vc.presentedViewController) {
                dispatch_semaphore_signal(finished);
                return;
            }
            UIAlertController *prompt = [UIAlertController alertControllerWithTitle:server ? @"修改服务器地址" : @"输入消息"
                message:nil preferredStyle:UIAlertControllerStyleAlert];
            [prompt addTextFieldWithConfigurationHandler:^(UITextField *field) {
                field.text = prefill;
                field.accessibilityLabel = server ? @"服务器地址" : @"消息";
                field.clearButtonMode = UITextFieldViewModeWhileEditing;
                field.autocorrectionType = UITextAutocorrectionTypeNo;
                field.autocapitalizationType = UITextAutocapitalizationTypeNone;
                field.smartDashesType = UITextSmartDashesTypeNo;
                field.smartQuotesType = UITextSmartQuotesTypeNo;
                field.spellCheckingType = UITextSpellCheckingTypeNo;
                field.keyboardType = server ? UIKeyboardTypeURL : UIKeyboardTypeDefault;
                field.returnKeyType = server ? UIReturnKeyGo : UIReturnKeySend;
            }];
            [prompt addAction:[UIAlertAction actionWithTitle:@"取消" style:UIAlertActionStyleCancel handler:^(UIAlertAction *a) {
                dispatch_semaphore_signal(finished);
            }]];
            __weak UIAlertController *weakPrompt = prompt;
            UIAlertAction *accept = [UIAlertAction actionWithTitle:server ? @"连接" : @"发送"
                style:UIAlertActionStyleDefault handler:^(UIAlertAction *a) {
                    result = weakPrompt.textFields.firstObject.text;
                    if (server) result = [result stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
                    dispatch_semaphore_signal(finished);
                }];
            [prompt addAction:accept];
            prompt.preferredAction = accept;
            [vc presentViewController:prompt animated:YES completion:^{
                UITextField *field = prompt.textFields.firstObject;
                [field becomeFirstResponder];
                if (server) [field selectAll:nil];
            }];
        });
        dispatch_semaphore_wait(finished, DISPATCH_TIME_FOREVER);
        if (!result) return NULL;
        NSUInteger count = result.length;
        unichar *buffer = calloc(count+1, sizeof(*buffer));
        if (!buffer) return NULL;
        [result getCharacters:buffer range:NSMakeRange(0,count)];
        jstring string = (*env)->NewString(env,buffer,(jsize)count);
        free(buffer);
        return string;
    }
}
