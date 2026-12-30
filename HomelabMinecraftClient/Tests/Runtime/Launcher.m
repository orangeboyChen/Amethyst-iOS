// Run the launch profile in an iOS simulator process without an account or server.
#import <Foundation/Foundation.h>
#include <unistd.h>
#include <dlfcn.h>
int runGame(int, char **, int, char **, const char *, int, char **);
int main(int argc, char **argv) {
    @autoreleasepool {
        BOOL fluids = argc == 4 && !strcmp(argv[3], "--fluid-check");
        BOOL check = fluids || (argc == 4 && !strcmp(argv[3], "--framework-check"));
        if (!check && argc != 3) return 1;
        NSString *root = @(argv[1]);
        NSString *dir = @(argv[2]);
        if (chdir(argv[2])) return 2;
        NSString *launch = [root stringByAppendingPathComponent:@"launch.json"];
        NSString *config = [NSString stringWithContentsOfFile:launch encoding:NSUTF8StringEncoding error:NULL];
        config = [[config stringByReplacingOccurrencesOfString:@"@APP" withString:root]
                     stringByReplacingOccurrencesOfString:@"@WORK" withString:dir];
        NSArray *a = [NSJSONSerialization JSONObjectWithData:[config dataUsingEncoding:NSUTF8StringEncoding] options:0 error:NULL];
        if (a.count != 3 || [a[0] count] > 120 || [a[2] count] > 116) return 3;
        if (check) {
            setenv("BUNDLE_PATH",argv[1],1);
            setenv("AME_HOME",argv[2],1);
            setenv("RENDERER","libtinygl4angle.dylib",1);
            NSString *bridge = [root stringByAppendingPathComponent:@"Frameworks/HomelabBridge.framework/HomelabBridge"];
            if (!dlopen(bridge.fileSystemRepresentation, RTLD_GLOBAL | RTLD_LAZY)) {
                fprintf(stderr, "%s\n", dlerror());
                return 4;
            }
        }
        NSArray *game = check ? @[] : [a[2] arrayByAddingObjectsFromArray:@[@"--username", @"HomelabSmoke",
             @"--uuid", @"00000000000040008000000000000001", @"--accessToken", @"offline", @"--userType", @"legacy"]];
        char *flags[128],*input[128];
        for (int i = 0; i < [a[0] count]; i++) {
            NSString *option = a[0][i];
            if (check && [option hasPrefix:@"-Djava.class.path="]) {
                option = [option stringByAppendingFormat:@":%@", dir];
            }
            flags[i] = strdup(option.UTF8String);
        }
        for (int i=0;i<game.count;i++) input[i]=(char*)[game[i] UTF8String];
        setenv("BUNDLE_PATH",argv[1],1);
        NSString *home = [root stringByAppendingPathComponent:@"lib"];
        char *args[] = {"java",(char *)home.UTF8String,"",""};
        return runGame(4,args,(int)[a[0] count],flags,fluids ? "FluidCheck" : check ? "FrameworkCheck" : [a[1] UTF8String],(int)game.count,input);
    }
}
