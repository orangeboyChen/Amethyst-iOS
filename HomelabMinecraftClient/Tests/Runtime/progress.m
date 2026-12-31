#import "../../Sources/App/LaunchProgress.h"
#include <stdio.h>

@interface LaunchProgress (Check)
- (void)update;
@end

static NSString *detail(LaunchProgress *view) {
    UILabel *label = [view valueForKey:@"detail"];
    return label.text;
}

int main(void) {
    @autoreleasepool {
        NSString *path = [NSTemporaryDirectory() stringByAppendingPathComponent:NSUUID.UUID.UUIDString];
        [NSData.data writeToFile:path atomically:YES];
        NSFileHandle *out = [NSFileHandle fileHandleForWritingAtPath:path];
        UIView *root = [[UIView alloc] initWithFrame:CGRectMake(0,0,844,390)];
        LaunchProgress *view = [[LaunchProgress alloc] initWithFrame:root.bounds];
        [root addSubview:view];
        [view follow:path];
        void (^send)(NSString *) = ^(NSString *line) {
            [out writeData:[line dataUsingEncoding:NSUTF8StringEncoding]];
            [view update];
        };
        send(@"Java VM initialized\nFound mod file \"private-path\"\n");
        if (![detail(view) isEqual:@"扫描模组文件"]) return 1;
        send(@"Launching target client\nOpenGL Renderer: test\n");
        NSData *utf = [@"[LaunchTask] Mod Construction|测试模组\n" dataUsingEncoding:NSUTF8StringEncoding];
        [out writeData:[utf subdataWithRange:NSMakeRange(0, utf.length-2)]];
        [view update];
        if (![detail(view) isEqual:@"准备模组运行环境"]) return 2;
        [out writeData:[utf subdataWithRange:NSMakeRange(utf.length-2, 2)]];
        [view update];
        if (![detail(view) isEqual:@"初始化模组 · 测试模组"]) return 3;
        send(@"[LaunchTask] Registry initialization|Create\nnot a task\n");
        if (![detail(view) isEqual:@"初始化注册表 · Create"]) return 4;
        send(@"Reloading ResourceManager:\n[LaunchTask] Sided setup|Late\n");
        if (![detail(view) isEqual:@"读取资源包"]) return 5;
        send(@"[HOMELAB] interactive\n");
        if (view.superview || [view valueForKey:@"timer"]) return 6;
        [out closeFile];
        [NSFileManager.defaultManager removeItemAtPath:path error:NULL];
        puts("PASS launch stages, split UTF-8, active mods, stale workers and dismissal");
    }
}
